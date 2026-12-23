package com.oa.boot.datascope;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.oa.common.datascope.DataScopeContext;
import com.oa.common.datascope.DataScopeType;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * 数据权限解析服务：按当前登录用户实时解析最终生效的数据范围。
 *
 * <p>规则：</p>
 * <ul>
 *   <li>只统计启用且未删除的角色（{@code sys_role.status=1 AND deleted=0}）。</li>
 *   <li>多角色取并集：任一角色为 {@code 4 全公司} 则直接全公司；否则按
 *       {@code 3 本部门及下级 > 2 本部门 > 1 本人} 取最大范围；没有有效角色时按 {@code 本人} 兜底。</li>
 *   <li>用户不存在、停用或已删除时返回 {@link DataScopeType#NONE}（无可见数据）。</li>
 *   <li>部门范围只包含启用且未删除的部门；用户所属部门不可用时按无可见数据处理，
 *       不降级为本人，避免停用部门仍被查询。</li>
 *   <li>{@code 本部门及下级} 通过 {@code sys_dept.ancestors} 物化路径与 {@code id} 一次性查询，
 *       并再次在 SQL 中过滤 {@code status=1 AND deleted=0}。</li>
 * </ul>
 *
 * <p>所有查询每次请求实时执行，角色 {@code data_scope} 或部门树调整后下一次查询立即生效。</p>
 */
@Service
public class DataScopeService {

    private static final Logger log = LoggerFactory.getLogger(DataScopeService.class);
    private static final int STATUS_ENABLED = 1;
    private static final int DELETED_NO = 0;
    private static final Pattern ANCESTORS_PATTERN = Pattern.compile("\\d+(,\\d+)*");

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;

    public DataScopeService(SysUserMapper userMapper, SysDeptMapper deptMapper, SysRoleMapper roleMapper) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
    }

    /**
     * 解析当前 Spring Security 认证主体的数据权限范围。
     *
     * <p>未认证、匿名用户或认证主体不是本系统 JWT 时返回无可见数据，保证 fail-closed。</p>
     */
    public DataScopeContext currentScope() {
        Long userId = currentUserId();
        if (userId == null) {
            return DataScopeContext.none(null);
        }
        return resolveForUser(userId);
    }

    /**
     * 解析指定用户的数据权限范围。
     *
     * @param userId 用户 ID
     * @return 最终生效的数据权限上下文
     */
    public DataScopeContext resolveForUser(Long userId) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        if (!isActiveUser(user)) {
            return DataScopeContext.none(userId);
        }

        DataScopeType type = resolveType(roleMapper.selectDataScopesByUserId(userId));
        Long deptId = user.getDeptId();
        return switch (type) {
            case ALL -> DataScopeContext.all(userId, deptId);
            case SELF -> DataScopeContext.self(userId, deptId);
            case DEPT -> resolveDeptScope(userId, deptId, DataScopeType.DEPT);
            case DEPT_AND_CHILD -> resolveDeptScope(userId, deptId, DataScopeType.DEPT_AND_CHILD);
            case NONE -> DataScopeContext.none(userId);
        };
    }

    private DataScopeContext resolveDeptScope(Long userId, Long deptId, DataScopeType scope) {
        SysDept dept = activeDept(deptId);
        if (dept == null) {
            return DataScopeContext.none(userId);
        }
        if (scope == DataScopeType.DEPT) {
            return DataScopeContext.dept(scope, userId, deptId, List.of(deptId));
        }

        String path = subtreePath(dept, deptId);
        if (path == null) {
            log.warn("部门 {} 的 ancestors 格式非法，数据权限按无可见数据处理", deptId);
            return DataScopeContext.none(userId);
        }
        List<Long> rows = deptMapper.selectActiveSubtreeIds(deptId, path);
        Set<Long> deptIds = new LinkedHashSet<>();
        deptIds.add(deptId);
        if (rows != null) {
            for (Long id : rows) {
                if (id != null && id > 0) {
                    deptIds.add(id);
                }
            }
        }
        return DataScopeContext.dept(scope, userId, deptId, new ArrayList<>(deptIds));
    }

    /**
     * 合并多个启用角色的数据权限范围：全公司优先，其次 本部门及下级 > 本部门 > 本人。
     */
    private DataScopeType resolveType(List<Integer> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return DataScopeType.SELF;
        }
        boolean hasDept = false;
        boolean hasDeptAndChild = false;
        for (Integer code : scopes) {
            DataScopeType type = DataScopeType.fromCode(code);
            if (type == null) {
                continue;
            }
            if (type == DataScopeType.ALL) {
                return DataScopeType.ALL;
            }
            if (type == DataScopeType.DEPT_AND_CHILD) {
                hasDeptAndChild = true;
            } else if (type == DataScopeType.DEPT) {
                hasDept = true;
            }
        }
        if (hasDeptAndChild) {
            return DataScopeType.DEPT_AND_CHILD;
        }
        if (hasDept) {
            return DataScopeType.DEPT;
        }
        return DataScopeType.SELF;
    }

    private SysDept activeDept(Long deptId) {
        if (deptId == null) {
            return null;
        }
        SysDept dept = deptMapper.selectById(deptId);
        if (dept == null
                || !Integer.valueOf(STATUS_ENABLED).equals(dept.getStatus())
                || !Integer.valueOf(DELETED_NO).equals(dept.getDeleted())) {
            return null;
        }
        return dept;
    }

    /**
     * 构造某部门子树的完整物化路径：{@code ancestors + "," + deptId}。
     * ancestors 必须是逗号分隔的正整数 ID 序列，防止异常数据导致 LIKE 前缀污染。
     */
    private String subtreePath(SysDept dept, Long deptId) {
        String ancestors = dept.getAncestors();
        if (ancestors == null) {
            return null;
        }
        String normalized = ancestors.trim();
        if (!ANCESTORS_PATTERN.matcher(normalized).matches()) {
            return null;
        }
        return normalized + "," + deptId;
    }

    private boolean isActiveUser(SysUser user) {
        return user != null
                && Integer.valueOf(STATUS_ENABLED).equals(user.getStatus())
                && Integer.valueOf(DELETED_NO).equals(user.getDeleted());
    }

    private Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof Jwt jwt) {
            return parseUserId(jwt.getSubject());
        }
        return null;
    }

    private Long parseUserId(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}