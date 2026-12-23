package com.oa.boot.datascope;

import java.util.List;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.oa.common.datascope.DataPermission;
import com.oa.common.datascope.DataScopeContext;
import com.oa.common.datascope.DataScopeType;

import net.sf.jsqlparser.expression.Alias;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Table;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OaDataPermissionHandlerTest {

    @Mock
    private ObjectProvider<DataScopeService> serviceProvider;

    @Mock
    private DataScopeService dataScopeService;

    private OaDataPermissionHandler handler;

    @BeforeEach
    void setUp() {
        lenient().when(serviceProvider.getObject()).thenReturn(dataScopeService);
        handler = new OaDataPermissionHandler(serviceProvider);
    }

    @Test
    void unannotatedOrUnknownStatementIsNotFiltered() {
        assertThat(handler.getSqlSegment(table("sys_user"), null, statement(PlainMapper.class, "list")))
                .isNull();
        assertThat(handler.getSqlSegment(table("sys_user"), null, "no.such.Class.method")).isNull();
        verifyNoInteractions(dataScopeService);
    }

    @Test
    void tableMismatchIsNotFiltered() {
        assertThat(handler.getSqlSegment(table("sys_dept"), null, statement(ScopedMapper.class, "selectUsers")))
                .isNull();
        verifyNoInteractions(dataScopeService);
    }

    @Test
    void selfScopeInjectsQualifiedOwnerCondition() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.self(9303L, 9301L));
        Table aliased = table("sys_user");
        aliased.setAlias(new Alias("u"));

        Expression expression = handler.getSqlSegment(aliased, null,
                statement(AliasMapper.class, "selectAliased"));

        assertThat(expression).hasToString("u.created_by = 9303");
    }

    @Test
    void deptScopeInjectsInConditionQualifiedByTableNameWhenNoAlias() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.dept(
                DataScopeType.DEPT, 9302L, 9301L, List.of(9301L)));

        Expression expression = handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"));

        assertThat(expression).hasToString("sys_user.dept_id IN (9301)");
    }

    @Test
    void deptAndChildInjectsAllVisibleDepartments() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.dept(
                DataScopeType.DEPT_AND_CHILD, 9301L, 9301L, List.of(9301L, 9302L)));
        Table aliased = table("sys_user");
        aliased.setAlias(new Alias("u"));

        Expression expression = handler.getSqlSegment(aliased, null,
                statement(AliasMapper.class, "selectAliased"));

        assertThat(expression).hasToString("u.dept_id IN (9301, 9302)");
    }

    @Test
    void customColumnsAreUsedFromAnnotation() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.dept(
                DataScopeType.DEPT, 5L, 3L, List.of(3L, 4L)));
        Table aliased = table("biz_leave_apply");
        aliased.setAlias(new Alias("l"));

        Expression expression = handler.getSqlSegment(aliased, null,
                statement(CustomColumnMapper.class, "list"));

        assertThat(expression).hasToString("l.org_id IN (3, 4)");
    }

    @Test
    void allScopeAddsNoCondition() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.all(9300L, 9301L));

        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).isNull();
    }

    @Test
    void noneOrIncompleteContextFallsBackToAlwaysFalse() {
        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).hasToString("1 = 0");

        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.none(7L));
        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).hasToString("1 = 0");

        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.dept(
                DataScopeType.DEPT, 7L, 3L, List.of()));
        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).hasToString("1 = 0");

        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.self(null, 3L));
        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).hasToString("1 = 0");

        when(serviceProvider.getObject()).thenReturn(null);
        assertThat(handler.getSqlSegment(table("sys_user"), null,
                statement(ScopedMapper.class, "selectUsers"))).hasToString("1 = 0");
    }

    @Test
    void classLevelAnnotationIsFallbackAndMethodLevelOverrides() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.self(5L, 3L));

        assertThat(handler.getSqlSegment(table("biz_leave_apply"), null,
                statement(ClassScopedMapper.class, "listAll")))
                .hasToString("biz_leave_apply.applicant_id = 5");
        assertThat(handler.getSqlSegment(table("biz_expense_apply"), null,
                statement(ClassScopedMapper.class, "listExpense")))
                .hasToString("biz_expense_apply.created_by = 5");
        assertThat(handler.getSqlSegment(table("biz_leave_apply"), null,
                statement(ClassScopedMapper.class, "listExpense"))).isNull();
    }

    @Test
    void invalidAnnotationIdentifierFailsFast() {
        assertThatThrownBy(() -> handler.getSqlSegment(table("sys_user"), null,
                statement(InvalidMapper.class, "list")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("table");
        verifyNoInteractions(dataScopeService);
    }

    @Test
    void quotedTableAndAliasAreNormalized() {
        when(dataScopeService.currentScope()).thenReturn(DataScopeContext.self(5L, 3L));
        Table quoted = new Table("`sys_user`");
        quoted.setAlias(new Alias("`u`"));

        Expression expression = handler.getSqlSegment(quoted, null,
                statement(AliasMapper.class, "selectAliased"));

        assertThat(expression).hasToString("u.created_by = 5");
    }

    @Test
    void handlerImplementsMultiDataPermissionHandlerContract() {
        assertThat(handler).isInstanceOf(MultiDataPermissionHandler.class);
    }

    private static Table table(String name) {
        return new Table(name);
    }

    private static String statement(Class<?> mapperClass, String methodName) {
        return mapperClass.getName() + "." + methodName;
    }

    interface PlainMapper {
        void list();
    }

    interface ScopedMapper {
        @DataPermission(table = "sys_user")
        void selectUsers();
    }

    interface AliasMapper {
        @DataPermission(table = "sys_user")
        void selectAliased();
    }

    interface CustomColumnMapper {
        @DataPermission(table = "biz_leave_apply", deptColumn = "org_id", ownerColumn = "applicant_id")
        void list();
    }

    @DataPermission(table = "biz_leave_apply", deptColumn = "org_id", ownerColumn = "applicant_id")
    interface ClassScopedMapper {
        void listAll();

        @DataPermission(table = "biz_expense_apply")
        void listExpense();
    }

    interface InvalidMapper {
        @DataPermission(table = "sys_user; drop table sys_user")
        void list();
    }
}