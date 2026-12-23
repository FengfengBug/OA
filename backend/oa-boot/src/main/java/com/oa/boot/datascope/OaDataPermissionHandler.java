package com.oa.boot.datascope;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Pattern;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.oa.common.datascope.DataPermission;
import com.oa.common.datascope.DataScopeContext;
import com.oa.common.datascope.DataScopeType;

import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 基于 MyBatis-Plus {@code DataPermissionInterceptor} 的数据权限 SQL 改写处理器。
 *
 * <p>仅对标注了 {@link DataPermission} 的 Mapper 语句且表名匹配的物理表注入条件；</p>
 * <ul>
 *   <li>{@code ALL}：返回 {@code null}，不追加任何条件；</li>
 *   <li>{@code SELF}：{@code <用户列> = 当前用户ID}；</li>
 *   <li>{@code DEPT} / {@code DEPT_AND_CHILD}：{@code <部门列> IN (可见启用部门ID...)}；</li>
 *   <li>{@code NONE}、未认证或上下文缺失：{@code 1 = 0}（fail-closed）。</li>
 * </ul>
 *
 * <p>通过 {@link ObjectProvider} 延迟获取 {@link DataScopeService}，避免
 * Mapper → SqlSessionFactory → 拦截器 → 处理器 → Service → Mapper 的启动期循环依赖。</p>
 */
@Component
public class OaDataPermissionHandler implements MultiDataPermissionHandler {

    private static final Logger log = LoggerFactory.getLogger(OaDataPermissionHandler.class);
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final ObjectProvider<DataScopeService> dataScopeServiceProvider;
    private final ConcurrentMap<String, Optional<Rule>> ruleCache = new ConcurrentHashMap<>();

    public OaDataPermissionHandler(ObjectProvider<DataScopeService> dataScopeServiceProvider) {
        this.dataScopeServiceProvider = dataScopeServiceProvider;
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (table == null || mappedStatementId == null || mappedStatementId.isBlank()) {
            return null;
        }
        Rule rule = findRule(mappedStatementId);
        if (rule == null || !rule.table().equalsIgnoreCase(normalizeTableName(table))) {
            return null;
        }
        DataScopeContext context = currentScope();
        return buildCondition(context, rule, qualifier(table));
    }

    private DataScopeContext currentScope() {
        DataScopeService service = dataScopeServiceProvider.getObject();
        if (service == null) {
            return DataScopeContext.none(null);
        }
        return service.currentScope();
    }

    private Expression buildCondition(DataScopeContext context, Rule rule, String qualifier) {
        if (context == null || context.scope() == DataScopeType.NONE) {
            return alwaysFalse();
        }
        return switch (context.scope()) {
            case ALL -> null;
            case SELF -> {
                if (context.userId() == null) {
                    yield alwaysFalse();
                }
                yield new EqualsTo(column(qualifier, rule.ownerColumn()),
                        new LongValue(context.userId()));
            }
            case DEPT, DEPT_AND_CHILD -> {
                List<Expression> deptValues = new ArrayList<>();
                for (Long deptId : context.deptIds()) {
                    if (deptId != null) {
                        deptValues.add(new LongValue(deptId));
                    }
                }
                if (deptValues.isEmpty()) {
                    yield alwaysFalse();
                }
                yield new InExpression(column(qualifier, rule.deptColumn()),
                        new ParenthesedExpressionList<Expression>(deptValues));
            }
            case NONE -> alwaysFalse();
        };
    }

    private Rule findRule(String mappedStatementId) {
        Optional<Rule> cached = ruleCache.get(mappedStatementId);
        if (cached != null) {
            return cached.orElse(null);
        }
        Optional<Rule> resolved = resolveRule(mappedStatementId);
        ruleCache.putIfAbsent(mappedStatementId, resolved);
        return resolved.orElse(null);
    }

    private Optional<Rule> resolveRule(String mappedStatementId) {
        int separator = mappedStatementId.lastIndexOf('.');
        if (separator <= 0 || separator == mappedStatementId.length() - 1) {
            return Optional.empty();
        }
        String className = mappedStatementId.substring(0, separator);
        String methodName = mappedStatementId.substring(separator + 1);
        Class<?> mapperClass = loadClass(className);
        if (mapperClass == null) {
            return Optional.empty();
        }

        DataPermission annotation = null;
        for (Method method : mapperClass.getMethods()) {
            if (!method.getName().equals(methodName)) {
                continue;
            }
            DataPermission candidate = method.getAnnotation(DataPermission.class);
            if (candidate != null) {
                annotation = candidate;
                break;
            }
        }
        if (annotation == null) {
            annotation = findTypeAnnotation(mapperClass);
        }
        if (annotation == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(toRule(annotation));
        } catch (IllegalStateException ex) {
            log.error("Mapper 语句 {} 的 @DataPermission 配置非法: {}", mappedStatementId, ex.getMessage());
            throw ex;
        }
    }

    private Rule toRule(DataPermission annotation) {
        return new Rule(
                requireIdentifier(annotation.table(), "table"),
                requireIdentifier(annotation.deptColumn(), "deptColumn"),
                requireIdentifier(annotation.ownerColumn(), "ownerColumn"));
    }

    private String requireIdentifier(String value, String attribute) {
        String trimmed = value == null ? "" : value.trim();
        if (!IDENTIFIER.matcher(trimmed).matches()) {
            throw new IllegalStateException("@DataPermission." + attribute + " 不是合法标识符: " + value);
        }
        return trimmed;
    }

    private DataPermission findTypeAnnotation(Class<?> mapperClass) {
        Deque<Class<?>> queue = new ArrayDeque<>();
        Set<Class<?>> visited = new HashSet<>();
        queue.add(mapperClass);
        while (!queue.isEmpty()) {
            Class<?> current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            DataPermission annotation = current.getAnnotation(DataPermission.class);
            if (annotation != null) {
                return annotation;
            }
            for (Class<?> iface : current.getInterfaces()) {
                queue.add(iface);
            }
            Class<?> superclass = current.getSuperclass();
            if (superclass != null && superclass != Object.class) {
                queue.add(superclass);
            }
        }
        return null;
    }

    private Class<?> loadClass(String className) {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = OaDataPermissionHandler.class.getClassLoader();
        }
        try {
            return Class.forName(className, false, classLoader);
        } catch (ClassNotFoundException | LinkageError ex) {
            return null;
        }
    }

    private String normalizeTableName(Table table) {
        String name = table.getUnquotedName();
        if (name == null || name.isBlank()) {
            name = table.getName();
        }
        if (name == null) {
            return null;
        }
        String normalized = stripIdentifierQuotes(name.trim());
        int dot = normalized.lastIndexOf('.');
        if (dot >= 0 && dot < normalized.length() - 1) {
            normalized = stripIdentifierQuotes(normalized.substring(dot + 1));
        }
        return normalized;
    }

    private String qualifier(Table table) {
        String alias = table.getAlias() == null ? null : stripIdentifierQuotes(table.getAlias().getName());
        String candidate = alias != null && !alias.isBlank() ? alias : normalizeTableName(table);
        return candidate != null && IDENTIFIER.matcher(candidate).matches() ? candidate : null;
    }

    private String stripIdentifierQuotes(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 2) {
            char first = trimmed.charAt(0);
            char last = trimmed.charAt(trimmed.length() - 1);
            if ((first == '`' && last == '`') || (first == '"' && last == '"')
                    || (first == '[' && last == ']')) {
                return trimmed.substring(1, trimmed.length() - 1).trim();
            }
        }
        return trimmed;
    }

    private Column column(String qualifier, String columnName) {
        if (qualifier == null) {
            return new Column(columnName);
        }
        return new Column(new Table(qualifier), columnName);
    }

    private Expression alwaysFalse() {
        return new EqualsTo(new LongValue(1), new LongValue(0));
    }

    private record Rule(String table, String deptColumn, String ownerColumn) {
    }
}