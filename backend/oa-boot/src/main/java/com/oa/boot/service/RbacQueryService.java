package com.oa.boot.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.oa.boot.dto.auth.CurrentUserResponse;
import com.oa.boot.dto.auth.UserProfile;
import com.oa.boot.dto.menu.MenuNode;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysMenu;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysMenuMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * RBAC 实时查询服务：角色、权限标识、动态菜单树与当前用户上下文。
 *
 * <p>权限与菜单均按请求实时读取数据库，角色停用、按钮权限收回或菜单隐藏后立即生效，
 * 不依赖访问令牌签发时的角色快照（JWT 中的 roles claim 仅用于展示与排障）。</p>
 */
@Service
public class RbacQueryService {

    public static final String SESSION_INVALID_MESSAGE = "登录状态已失效，请重新登录";
    private static final String MENU_TYPE_DIRECTORY = "M";
    private static final String MENU_TYPE_MENU = "C";
    private static final int VISIBLE_YES = 1;
    private static final int DELETED_NO = 0;

    private static final Comparator<SysMenu> MENU_ORDER = Comparator
            .comparing((SysMenu menu) -> menu.getSortOrder() == null ? Integer.MAX_VALUE : menu.getSortOrder())
            .thenComparing(menu -> menu.getId() == null ? Long.MAX_VALUE : menu.getId());

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;

    public RbacQueryService(SysUserMapper userMapper, SysDeptMapper deptMapper,
            SysRoleMapper roleMapper, SysMenuMapper menuMapper) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
        this.menuMapper = menuMapper;
    }

    /**
     * 判断用户是否存在、未删除且处于启用状态。
     */
    public boolean isActiveUser(Long userId) {
        if (userId == null) {
            return false;
        }
        SysUser user = userMapper.selectById(userId);
        return isActive(user);
    }

    /**
     * 用户拥有的启用角色编码（去空去重，保持角色排序）。
     */
    public List<String> findRoleCodes(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<String> rows = roleMapper.selectRoleCodesByUserId(userId);
        return distinctNonBlank(rows);
    }

    /**
     * 用户拥有的权限标识集合（目录/菜单/按钮权限串并集，去空去重）。
     */
    public List<String> findPermissions(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<String> rows = menuMapper.selectPermissionsByUserId(userId);
        return distinctNonBlank(rows);
    }

    /**
     * 构建 Spring Security 权限集合：ROLE_&lt;角色编码&gt; 与原始权限标识。
     */
    public List<GrantedAuthority> loadAuthorities(Long userId) {
        Set<String> authorities = new LinkedHashSet<>();
        for (String roleCode : findRoleCodes(userId)) {
            authorities.add("ROLE_" + roleCode);
        }
        authorities.addAll(findPermissions(userId));
        List<GrantedAuthority> result = new ArrayList<>(authorities.size());
        for (String authority : authorities) {
            result.add(new SimpleGrantedAuthority(authority));
        }
        return List.copyOf(result);
    }

    /**
     * 加载当前用户上下文（资料 + 角色 + 权限标识）。
     *
     * @throws BusinessException 用户不存在、已删除或已停用时抛出 401
     */
    public CurrentUserResponse loadCurrentUser(Long userId) {
        SysUser user = userId == null ? null : userMapper.selectById(userId);
        if (!isActive(user)) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, SESSION_INVALID_MESSAGE);
        }
        List<String> roles = findRoleCodes(user.getId());
        List<String> permissions = findPermissions(user.getId());
        return new CurrentUserResponse(buildUserProfile(user, roles), permissions);
    }

    /**
     * 构建用户资料（含部门名称与启用角色编码）。
     */
    public UserProfile buildUserProfile(SysUser user, List<String> roles) {
        List<String> safeRoles = roles == null ? List.of() : List.copyOf(roles);
        SysDept dept = user.getDeptId() == null ? null : deptMapper.selectById(user.getDeptId());
        String deptName = dept == null || Integer.valueOf(1).equals(dept.getDeleted())
                ? null
                : dept.getDeptName();
        return new UserProfile(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                user.getNickname(),
                user.getAvatarUrl(),
                user.getDeptId(),
                deptName,
                safeRoles);
    }

    /**
     * 当前用户的动态路由菜单树：仅可见目录（M）与菜单（C），不含按钮，自动裁剪空目录。
     */
    public List<MenuNode> findUserMenuTree(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<SysMenu> rows = menuMapper.selectEnabledMenusByUserId(userId);
        List<SysMenu> eligible = rows == null ? List.of() : rows.stream()
                .filter(menu -> menu.getId() != null)
                .filter(menu -> MENU_TYPE_DIRECTORY.equals(menu.getMenuType())
                        || MENU_TYPE_MENU.equals(menu.getMenuType()))
                .filter(menu -> Integer.valueOf(VISIBLE_YES).equals(menu.getVisible()))
                .toList();
        return buildTree(eligible, true);
    }

    /**
     * 全部启用菜单树（含按钮 F 与隐藏节点），用于系统菜单只读接口。
     */
    public List<MenuNode> findAllMenuTree() {
        List<SysMenu> rows = menuMapper.selectAllEnabledMenus();
        return buildTree(rows == null ? List.of() : rows, false);
    }

    /**
     * 判断当前认证主体是否拥有指定权限标识（精确匹配）。
     */
    public boolean hasPermission(String permission) {
        if (permission == null || permission.isBlank()) {
            return false;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            if (permission.equals(authority.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private List<MenuNode> buildTree(List<SysMenu> rows, boolean routeView) {
        List<SysMenu> sorted = new ArrayList<>(rows);
        sorted.removeIf(menu -> menu.getId() == null);
        sorted.sort(MENU_ORDER);

        Map<Long, SysMenu> byId = new LinkedHashMap<>();
        for (SysMenu menu : sorted) {
            byId.putIfAbsent(menu.getId(), menu);
        }

        Map<Long, List<SysMenu>> childrenByParent = new LinkedHashMap<>();
        List<SysMenu> roots = new ArrayList<>();
        for (SysMenu menu : byId.values()) {
            Long parentId = menu.getParentId() == null ? 0L : menu.getParentId();
            if (parentId == 0L) {
                roots.add(menu);
            } else if (byId.containsKey(parentId)) {
                childrenByParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(menu);
            }
            // 父节点不在可访问集合内（例如父目录被停用或无权限）时，该节点不会出现在树中
        }

        List<MenuNode> nodes = new ArrayList<>();
        for (SysMenu root : roots) {
            MenuNode node = toNode(root, childrenByParent, routeView, new LinkedHashSet<>());
            if (node != null) {
                nodes.add(node);
            }
        }
        return List.copyOf(nodes);
    }

    private MenuNode toNode(SysMenu menu, Map<Long, List<SysMenu>> childrenByParent,
            boolean routeView, Set<Long> path) {
        if (!path.add(menu.getId())) {
            return null;
        }
        List<MenuNode> children = new ArrayList<>();
        for (SysMenu child : childrenByParent.getOrDefault(menu.getId(), List.of())) {
            MenuNode childNode = toNode(child, childrenByParent, routeView, path);
            if (childNode != null) {
                children.add(childNode);
            }
        }
        path.remove(menu.getId());

        if (routeView && MENU_TYPE_DIRECTORY.equals(menu.getMenuType()) && children.isEmpty()) {
            return null;
        }
        return new MenuNode(
                menu.getId(),
                menu.getParentId() == null ? 0L : menu.getParentId(),
                menu.getMenuName(),
                menu.getMenuType(),
                menu.getPath(),
                menu.getComponent(),
                menu.getRedirect(),
                blankToNull(menu.getPermission()),
                menu.getIcon(),
                menu.getSortOrder(),
                menu.getVisible(),
                List.copyOf(children));
    }

    private boolean isActive(SysUser user) {
        return user != null
                && Integer.valueOf(1).equals(user.getStatus())
                && Integer.valueOf(DELETED_NO).equals(user.getDeleted());
    }

    private List<String> distinctNonBlank(List<String> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Set<String> result = new LinkedHashSet<>();
        for (String row : rows) {
            if (row != null && !row.isBlank()) {
                result.add(row.trim());
            }
        }
        return List.copyOf(result);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}