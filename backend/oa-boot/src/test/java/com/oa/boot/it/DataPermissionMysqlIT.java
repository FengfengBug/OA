package com.oa.boot.it;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.boot.it.mapper.DataScopeUserMapper;
import com.oa.system.entity.SysUser;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 数据权限拦截器真实 MySQL 集成验证（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 后设置 {@code OA_RUN_MYSQL_IT=true} 与数据库/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=DataPermissionMysqlIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。测试类带 {@code @Transactional}，全部测试数据自动回滚。</p>
 */
@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class DataPermissionMysqlIT {

    @Autowired
    private DataScopeUserMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted) VALUES
                (9300, 0,    '0',               'IT数据权限总部', 'IT_DP_DEPT_9300', 0, 1, 0),
                (9301, 9300, '0,9300',          'IT研发中心',     'IT_DP_DEPT_9301', 0, 1, 0),
                (9302, 9301, '0,9300,9301',     'IT研发一组',     'IT_DP_DEPT_9302', 0, 1, 0),
                (9303, 9301, '0,9300,9301',     'IT研发二组停用', 'IT_DP_DEPT_9303', 0, 0, 0),
                (9304, 9300, '0,9300',          'IT市场部',       'IT_DP_DEPT_9304', 0, 1, 0),
                (9305, 9304, '0,9300,9304',     'IT市场一组',     'IT_DP_DEPT_9305', 0, 1, 0),
                (9306, 9302, '0,9300,9301,9302','IT研发一组A',    'IT_DP_DEPT_9306', 0, 1, 0)
                """);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (9300, 'IT全公司角色',       'IT_DP_ALL',          4, 0, 1, 0),
                (9301, 'IT部门及下级角色',   'IT_DP_DEPT_CHILD',   3, 0, 1, 0),
                (9302, 'IT本部门角色',       'IT_DP_DEPT',         2, 0, 1, 0),
                (9303, 'IT本人角色',         'IT_DP_SELF',         1, 0, 1, 0),
                (9304, 'IT停用全公司角色',   'IT_DP_DISABLED_ALL', 4, 0, 0, 0)
                """);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted, created_by) VALUES
                (9300, 'it_dp_all',           'not-a-real-hash', 'IT全公司',          9301, 1, 0, 9300),
                (9301, 'it_dp_child_mgr',     'not-a-real-hash', 'IT部门主管',        9301, 1, 0, 9304),
                (9302, 'it_dp_dept_user',     'not-a-real-hash', 'IT部门员工',        9301, 1, 0, 9303),
                (9303, 'it_dp_self_user',     'not-a-real-hash', 'IT本人用户',        9301, 1, 0, 9303),
                (9304, 'it_dp_other_dept',    'not-a-real-hash', 'IT市场部用户',      9304, 1, 0, 9303),
                (9305, 'it_dp_multi_dept',    'not-a-real-hash', 'IT多角色本人部门',  9301, 1, 0, 9305),
                (9306, 'it_dp_multi_child',   'not-a-real-hash', 'IT多角色部门下级',  9301, 1, 0, 9306),
                (9307, 'it_dp_no_role',       'not-a-real-hash', 'IT无角色用户',      9301, 1, 0, 9307),
                (9308, 'it_dp_disabled_role', 'not-a-real-hash', 'IT停用角色用户',    9301, 1, 0, 9308),
                (9309, 'it_dp_child_dept',    'not-a-real-hash', 'IT研发一组用户',    9302, 1, 0, 9309),
                (9310, 'it_dp_inactive_dept', 'not-a-real-hash', 'IT停用部门用户',    9303, 1, 0, 9310),
                (9311, 'it_dp_market_child',  'not-a-real-hash', 'IT市场一组用户',    9305, 1, 0, 9311),
                (9312, 'it_dp_deep_child',    'not-a-real-hash', 'IT研发一组A用户',   9306, 1, 0, 9312)
                """);
        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (9300, 9300),
                (9301, 9301),
                (9302, 9302),
                (9303, 9303),
                (9304, 9302),
                (9305, 9303), (9305, 9302),
                (9306, 9303), (9306, 9301),
                (9308, 9304),
                (9309, 9302),
                (9310, 9302),
                (9311, 9303),
                (9312, 9302)
                """);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void allScopeSeesEveryRow() {
        authenticate(9300L);

        assertThat(queryIds()).containsExactly(9300L, 9301L, 9302L, 9303L, 9304L, 9305L,
                9306L, 9307L, 9308L, 9309L, 9310L, 9311L, 9312L);
    }

    @Test
    void deptAndChildSeesOwnDeptAndActiveDescendantsIncludingDeeperLevels() {
        authenticate(9301L);

        assertThat(queryIds()).containsExactly(9300L, 9301L, 9302L, 9303L, 9305L, 9306L,
                9307L, 9308L, 9309L, 9312L);
    }

    @Test
    void deptScopeSeesOnlyOwnDepartment() {
        authenticate(9302L);
        assertThat(queryIds()).hasSize(8).doesNotContain(9304L, 9309L, 9310L, 9311L, 9312L);

        authenticate(9309L);
        assertThat(queryIds()).containsExactly(9309L);

        authenticate(9304L);
        assertThat(queryIds()).containsExactly(9304L);

        authenticate(9312L);
        assertThat(queryIds()).containsExactly(9312L);
    }

    @Test
    void selfScopeSeesOwnCreatedRowsAcrossDepartments() {
        authenticate(9303L);

        assertThat(queryIds()).containsExactly(9302L, 9303L, 9304L);
    }

    @Test
    void multiRoleTakesWidestEffectiveScope() {
        authenticate(9305L);
        assertThat(queryIds()).hasSize(8).doesNotContain(9304L, 9309L, 9310L, 9311L, 9312L);

        authenticate(9306L);
        assertThat(queryIds()).containsExactly(9300L, 9301L, 9302L, 9303L, 9305L, 9306L,
                9307L, 9308L, 9309L, 9312L);
    }

    @Test
    void noRoleAndDisabledRoleFallBackToSelf() {
        authenticate(9307L);
        assertThat(queryIds()).containsExactly(9307L);

        authenticate(9308L);
        assertThat(queryIds()).containsExactly(9308L);
    }

    @Test
    void inactiveOwnDepartmentYieldsNoRows() {
        authenticate(9310L);

        assertThat(queryIds()).isEmpty();
    }

    @Test
    void unauthenticatedQueryReturnsNoRows() {
        SecurityContextHolder.clearContext();

        assertThat(queryIds()).isEmpty();
    }

    @Test
    void aliasedQueryPreservesExistingWhereAndAppliesQualifiedCondition() {
        authenticate(9301L);

        List<Long> ids = mapper.selectScopedUsersWithAlias().stream().map(SysUser::getId).toList();

        assertThat(ids).containsExactly(9300L, 9301L, 9302L, 9303L, 9305L, 9306L, 9307L,
                9308L, 9309L, 9312L);
    }

    @Test
    void paginatedQueryCountAndRecordsRespectDataScope() {
        authenticate(9301L);
        Page<SysUser> page = new Page<>(1, 4);

        IPage<SysUser> result = mapper.selectScopedUserPage(page);

        assertThat(result.getTotal()).isEqualTo(10L);
        assertThat(result.getRecords()).hasSize(4);
        assertThat(result.getRecords()).extracting(SysUser::getId)
                .containsExactly(9300L, 9301L, 9302L, 9303L);
    }

    @Test
    void updateOnlyAffectsRowsInsideDataScope() {
        authenticate(9302L);

        int updated = mapper.updateScopedRemark("dp-updated");

        assertThat(updated).isEqualTo(8);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username LIKE 'it_dp_%' AND remark = 'dp-updated'",
                Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE username LIKE 'it_dp_%' AND remark = 'dp-updated' "
                        + "AND dept_id <> 9301",
                Integer.class)).isZero();
    }

    @Test
    void interceptorIgnoreBypassesDataPermission() {
        authenticate(9303L);

        List<SysUser> rows = mapper.selectUsersIgnoringDataPermission();

        assertThat(rows).hasSize(13);
        assertThat(rows).extracting(SysUser::getId).contains(9304L, 9311L, 9312L);
    }

    private List<Long> queryIds() {
        return mapper.selectScopedUsers().stream().map(SysUser::getId).toList();
    }

    private static void authenticate(long userId) {
        Jwt jwt = Jwt.withTokenValue("it-token")
                .header("alg", "HS256")
                .claim("sub", String.valueOf(userId))
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of()));
    }
}