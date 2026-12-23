package com.oa.boot.datascope;

import java.util.List;

import com.oa.common.datascope.DataScopeContext;
import com.oa.common.datascope.DataScopeType;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DataScopeServiceTest {

    @Mock
    private SysUserMapper userMapper;

    @Mock
    private SysDeptMapper deptMapper;

    @Mock
    private SysRoleMapper roleMapper;

    private DataScopeService service;

    @BeforeEach
    void setUp() {
        service = new DataScopeService(userMapper, deptMapper, roleMapper);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anyAllRoleWinsWithoutQueryingDepartments() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of(2, 4, 3));

        DataScopeContext context = service.resolveForUser(7L);

        assertThat(context.scope()).isEqualTo(DataScopeType.ALL);
        assertThat(context.userId()).isEqualTo(7L);
        assertThat(context.deptId()).isEqualTo(20L);
        assertThat(context.deptIds()).isEmpty();
        assertThat(context.isAll()).isTrue();
        verifyNoInteractions(deptMapper);
    }

    @Test
    void multiRolePrefersDeptAndChildOverDeptAndSelf() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of(1, 2, 3));
        when(deptMapper.selectById(20L)).thenReturn(dept(20L, "0,10", 1, 0));
        when(deptMapper.selectActiveSubtreeIds(20L, "0,10,20")).thenReturn(List.of(20L, 21L, 22L));

        DataScopeContext context = service.resolveForUser(7L);

        assertThat(context.scope()).isEqualTo(DataScopeType.DEPT_AND_CHILD);
        assertThat(context.deptIds()).containsExactly(20L, 21L, 22L);
        verify(deptMapper).selectActiveSubtreeIds(20L, "0,10,20");
    }

    @Test
    void multiRolePrefersDeptOverSelf() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of(1, 2));
        when(deptMapper.selectById(20L)).thenReturn(dept(20L, "0,10", 1, 0));

        DataScopeContext context = service.resolveForUser(7L);

        assertThat(context.scope()).isEqualTo(DataScopeType.DEPT);
        assertThat(context.deptIds()).containsExactly(20L);
        verify(deptMapper).selectById(20L);
    }

    @Test
    void noEnabledRolesAndUnknownScopeFallBackToSelf() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of());
        when(userMapper.selectById(8L)).thenReturn(user(8L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(8L)).thenReturn(List.of(9, 0));

        DataScopeContext noRoles = service.resolveForUser(7L);
        DataScopeContext unknown = service.resolveForUser(8L);

        assertThat(noRoles.scope()).isEqualTo(DataScopeType.SELF);
        assertThat(noRoles.userId()).isEqualTo(7L);
        assertThat(noRoles.deptIds()).isEmpty();
        assertThat(unknown.scope()).isEqualTo(DataScopeType.SELF);
        verifyNoInteractions(deptMapper);
    }

    @Test
    void inactiveDeletedOrMissingUserIsDeniedAll() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, 20L, 0, 0));
        when(userMapper.selectById(2L)).thenReturn(user(2L, 20L, 1, 1));
        when(userMapper.selectById(3L)).thenReturn(null);

        DataScopeContext disabled = service.resolveForUser(1L);
        DataScopeContext deleted = service.resolveForUser(2L);
        DataScopeContext missing = service.resolveForUser(3L);
        DataScopeContext nullId = service.resolveForUser(null);

        assertThat(disabled.scope()).isEqualTo(DataScopeType.NONE);
        assertThat(disabled.hasData()).isFalse();
        assertThat(deleted.scope()).isEqualTo(DataScopeType.NONE);
        assertThat(missing.scope()).isEqualTo(DataScopeType.NONE);
        assertThat(nullId.scope()).isEqualTo(DataScopeType.NONE);
        verifyNoInteractions(roleMapper, deptMapper);
    }

    @Test
    void deptScopeRequiresActiveOwnDepartment() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(1L)).thenReturn(List.of(2));
        when(deptMapper.selectById(20L)).thenReturn(dept(20L, "0", 0, 0));
        when(userMapper.selectById(2L)).thenReturn(user(2L, 21L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(2L)).thenReturn(List.of(3));
        when(deptMapper.selectById(21L)).thenReturn(dept(21L, "0", 1, 1));
        when(userMapper.selectById(3L)).thenReturn(user(3L, 22L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(3L)).thenReturn(List.of(2));
        when(deptMapper.selectById(22L)).thenReturn(null);

        assertThat(service.resolveForUser(1L).scope()).isEqualTo(DataScopeType.NONE);
        assertThat(service.resolveForUser(2L).scope()).isEqualTo(DataScopeType.NONE);
        assertThat(service.resolveForUser(3L).scope()).isEqualTo(DataScopeType.NONE);
        verify(deptMapper, org.mockito.Mockito.never())
                .selectActiveSubtreeIds(org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void deptAndChildRejectsInvalidAncestorsWithoutQueryingSubtree() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(1L)).thenReturn(List.of(3));
        when(deptMapper.selectById(20L)).thenReturn(dept(20L, "0,10%", 1, 0));
        when(userMapper.selectById(2L)).thenReturn(user(2L, 21L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(2L)).thenReturn(List.of(3));
        when(deptMapper.selectById(21L)).thenReturn(dept(21L, " ", 1, 0));

        assertThat(service.resolveForUser(1L).scope()).isEqualTo(DataScopeType.NONE);
        assertThat(service.resolveForUser(2L).scope()).isEqualTo(DataScopeType.NONE);
        verify(deptMapper, org.mockito.Mockito.never())
                .selectActiveSubtreeIds(org.mockito.ArgumentMatchers.anyLong(),
                        org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void deptAndChildAlwaysIncludesOwnDeptAndFiltersInvalidRows() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of(3));
        when(deptMapper.selectById(20L)).thenReturn(dept(20L, "0", 1, 0));
        when(deptMapper.selectActiveSubtreeIds(20L, "0,20")).thenReturn(List.of(21L, 21L, 0L));

        DataScopeContext context = service.resolveForUser(7L);

        assertThat(context.scope()).isEqualTo(DataScopeType.DEPT_AND_CHILD);
        assertThat(context.deptIds()).containsExactly(20L, 21L);
    }

    @Test
    void currentScopeResolvesJwtSubjectAndDeniesAnonymousOrNonJwt() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, 20L, 1, 0));
        when(roleMapper.selectDataScopesByUserId(7L)).thenReturn(List.of(4));
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .claim("sub", "7")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        DataScopeContext context = service.currentScope();

        assertThat(context.scope()).isEqualTo(DataScopeType.ALL);
        assertThat(context.userId()).isEqualTo(7L);
        verify(userMapper).selectById(7L);

        SecurityContextHolder.clearContext();
        assertThat(service.currentScope().scope()).isEqualTo(DataScopeType.NONE);

        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertThat(service.currentScope().scope()).isEqualTo(DataScopeType.NONE);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("7", "n/a", List.of()));
        assertThat(service.currentScope().scope()).isEqualTo(DataScopeType.NONE);
    }

    @Test
    void currentScopeHandlesNonNumericJwtSubject() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .claim("sub", "not-a-number")
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        assertThat(service.currentScope().scope()).isEqualTo(DataScopeType.NONE);
        verifyNoInteractions(userMapper, roleMapper, deptMapper);
    }

    private static SysUser user(Long id, Long deptId, int status, int deleted) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setDeptId(deptId);
        user.setStatus(status);
        user.setDeleted(deleted);
        return user;
    }

    private static SysDept dept(Long id, String ancestors, int status, int deleted) {
        SysDept dept = new SysDept();
        dept.setId(id);
        dept.setAncestors(ancestors);
        dept.setStatus(status);
        dept.setDeleted(deleted);
        return dept;
    }
}