package com.oa.boot.service;

import java.util.ArrayList;
import java.util.List;

import com.oa.boot.dto.auth.CurrentUserResponse;
import com.oa.boot.dto.menu.MenuNode;
import com.oa.common.exception.BusinessException;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysMenu;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysMenuMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RbacQueryServiceTest {

    @Mock
    private SysUserMapper userMapper;

    @Mock
    private SysDeptMapper deptMapper;

    @Mock
    private SysRoleMapper roleMapper;

    @Mock
    private SysMenuMapper menuMapper;

    private RbacQueryService service;

    @BeforeEach
    void setUp() {
        service = new RbacQueryService(userMapper, deptMapper, roleMapper, menuMapper);
    }

    @Test
    void findUserMenuTreeBuildsVisibleTreePrunesEmptyDirsAndExcludesButtons() {
        when(menuMapper.selectEnabledMenusByUserId(7L)).thenReturn(List.of(
                menu(1L, 0L, "工作空间", "M", null, null, "LayoutGrid", 1, 1),
                menu(2L, 1L, "工作台", "C", "/dashboard", "dashboard/index", "LayoutDashboard", 1, 1),
                menu(3L, 1L, "隐藏菜单", "C", "/hidden", "dashboard/index", "EyeOff", 1, 0),
                menu(4L, 2L, "工作台按钮", "F", null, null, null, 0, 1),
                menu(5L, 0L, "空目录", "M", null, null, "Folder", 2, 1),
                menu(6L, 99L, "失联孤儿菜单", "C", "/orphan", "dashboard/index", "Unplug", 0, 1),
                menu(7L, 0L, "独立菜单", "C", "/standalone", "design-system/index", "Palette", 0, 1)));

        List<MenuNode> tree = service.findUserMenuTree(7L);

        assertThat(tree).extracting(MenuNode::id).containsExactly(7L, 1L);
        assertThat(tree.get(0).children()).isEmpty();
        MenuNode workspace = tree.get(1);
        assertThat(workspace.name()).isEqualTo("工作空间");
        assertThat(workspace.children()).extracting(MenuNode::id).containsExactly(2L);
        MenuNode dashboard = workspace.children().get(0);
        assertThat(dashboard.path()).isEqualTo("/dashboard");
        assertThat(dashboard.component()).isEqualTo("dashboard/index");
        assertThat(dashboard.children()).isEmpty();
    }

    @Test
    void findAllMenuTreeIncludesButtonsHiddenAndDisabledOrdering() {
        when(menuMapper.selectAllEnabledMenus()).thenReturn(List.of(
                menu(20L, 0L, "系统管理", "M", null, null, "Settings", 2, 1),
                menu(21L, 20L, "菜单与权限", "C", "/system/access", "system/access/index",
                        "ShieldCheck", 2, 1),
                menu(22L, 20L, "隐藏页面", "C", "/hidden", "dashboard/index", "EyeOff", 0, 1),
                menu(23L, 21L, "新增用户", "F", null, null, null, 1, 1),
                menu(24L, 21L, "删除用户", "F", null, null, null, 2, 1),
                menu(30L, 0L, "工作台", "C", "/dashboard", "dashboard/index", "LayoutDashboard", 1, 1)));

        List<MenuNode> tree = service.findAllMenuTree();

        assertThat(tree).extracting(MenuNode::id).containsExactly(30L, 20L);
        MenuNode system = tree.get(1);
        assertThat(system.children()).extracting(MenuNode::id).containsExactly(22L, 21L);
        MenuNode access = system.children().get(1);
        assertThat(access.children()).extracting(MenuNode::id).containsExactly(23L, 24L);
        assertThat(access.children()).extracting(MenuNode::type).containsOnly("F");
    }

    @Test
    void loadAuthoritiesCombinesEnabledRolesAndPermissionsAndDeduplicates() {
        when(roleMapper.selectRoleCodesByUserId(7L)).thenReturn(List.of("ADMIN", " MANAGER ", "ADMIN", " "));
        when(menuMapper.selectPermissionsByUserId(7L)).thenReturn(List.of(
                "system:menu:list", "dashboard:view", "system:menu:list", ""));

        List<GrantedAuthority> authorities = service.loadAuthorities(7L);

        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_ADMIN", "ROLE_MANAGER", "system:menu:list", "dashboard:view");
    }

    @Test
    void loadCurrentUserReturnsProfileRolesAndPermissions() {
        SysUser user = user(7L, "task33_admin", "测试管理员", 1, 0);
        when(userMapper.selectById(7L)).thenReturn(user);
        when(roleMapper.selectRoleCodesByUserId(7L)).thenReturn(List.of("TASK33_FULL"));
        when(menuMapper.selectPermissionsByUserId(7L)).thenReturn(List.of("dashboard:view", "system:menu:list"));
        when(deptMapper.selectById(10L)).thenReturn(dept(10L, "研发中心", 0));

        CurrentUserResponse response = service.loadCurrentUser(7L);

        assertThat(response.user().id()).isEqualTo(7L);
        assertThat(response.user().username()).isEqualTo("task33_admin");
        assertThat(response.user().deptName()).isEqualTo("研发中心");
        assertThat(response.user().roles()).containsExactly("TASK33_FULL");
        assertThat(response.permissions()).containsExactly("dashboard:view", "system:menu:list");
    }

    @Test
    void loadCurrentUserRejectsDisabledOrMissingUser() {
        when(userMapper.selectById(7L)).thenReturn(user(7L, "disabled_user", "停用用户", 0, 0));
        when(userMapper.selectById(8L)).thenReturn(null);
        SysUser deleted = user(9L, "deleted_user", "删除用户", 1, 1);
        when(userMapper.selectById(9L)).thenReturn(deleted);

        assertThatThrownBy(() -> service.loadCurrentUser(7L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.loadCurrentUser(8L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.loadCurrentUser(9L)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.loadCurrentUser(null)).isInstanceOf(BusinessException.class);
    }

    @Test
    void isActiveUserChecksStatusAndDeletedFlag() {
        when(userMapper.selectById(1L)).thenReturn(user(1L, "ok", "正常用户", 1, 0));
        when(userMapper.selectById(2L)).thenReturn(user(2L, "off", "停用用户", 0, 0));
        when(userMapper.selectById(3L)).thenReturn(user(3L, "gone", "删除用户", 1, 1));

        assertThat(service.isActiveUser(1L)).isTrue();
        assertThat(service.isActiveUser(2L)).isFalse();
        assertThat(service.isActiveUser(3L)).isFalse();
        assertThat(service.isActiveUser(4L)).isFalse();
        assertThat(service.isActiveUser(null)).isFalse();
    }

    @Test
    void hasPermissionRequiresAuthenticatedExactAuthority() {
        assertThat(service.hasPermission(null)).isFalse();
        assertThat(service.hasPermission(" ")).isFalse();
        assertThat(service.hasPermission("system:menu:list")).isFalse();

        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "alice", "n/a", List.of(new SimpleGrantedAuthority("system:menu:list"))));
        try {
            assertThat(service.hasPermission("system:menu:list")).isTrue();
            assertThat(service.hasPermission("system:menu")).isFalse();
            assertThat(service.hasPermission("SYSTEM:MENU:LIST")).isFalse();
        } finally {
            SecurityContextHolder.clearContext();
        }

        Authentication unauthenticated = mock(Authentication.class);
        when(unauthenticated.isAuthenticated()).thenReturn(false);
        SecurityContextHolder.getContext().setAuthentication(unauthenticated);
        try {
            assertThat(service.hasPermission("system:menu:list")).isFalse();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void nullUserIdsAndNullMapperRowsReturnEmptyCollections() {
        assertThat(service.findRoleCodes(null)).isEmpty();
        assertThat(service.findPermissions(null)).isEmpty();
        assertThat(service.findUserMenuTree(null)).isEmpty();

        when(roleMapper.selectRoleCodesByUserId(8L)).thenReturn(null);
        when(menuMapper.selectPermissionsByUserId(8L)).thenReturn(null);
        when(menuMapper.selectEnabledMenusByUserId(8L)).thenReturn(null);
        when(menuMapper.selectAllEnabledMenus()).thenReturn(null);

        assertThat(service.findRoleCodes(8L)).isEmpty();
        assertThat(service.findPermissions(8L)).isEmpty();
        assertThat(service.findUserMenuTree(8L)).isEmpty();
        assertThat(service.findAllMenuTree()).isEmpty();
    }

    private static SysMenu menu(Long id, Long parentId, String name, String type, String path,
            String component, String icon, int sortOrder, int visible) {
        SysMenu menu = new SysMenu();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setMenuName(name);
        menu.setMenuType(type);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setIcon(icon);
        menu.setSortOrder(sortOrder);
        menu.setVisible(visible);
        menu.setStatus(1);
        menu.setDeleted(0);
        if ("F".equals(type)) {
            menu.setPermission("perm:" + id);
        }
        return menu;
    }

    private static SysUser user(Long id, String username, String realName, int status, int deleted) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setRealName(realName);
        user.setDeptId(10L);
        user.setStatus(status);
        user.setDeleted(deleted);
        return user;
    }

    private static SysDept dept(Long id, String name, int deleted) {
        SysDept dept = new SysDept();
        dept.setId(id);
        dept.setDeptName(name);
        dept.setDeleted(deleted);
        return dept;
    }
}