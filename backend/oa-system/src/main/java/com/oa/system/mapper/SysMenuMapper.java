package com.oa.system.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.system.entity.SysMenu;

/**
 * 菜单与按钮权限 Mapper。
 */
public interface SysMenuMapper extends BaseMapper<SysMenu> {

    /**
     * 查询用户经启用角色获授的启用菜单（含目录、菜单、按钮），按排序值升序返回。
     *
     * @param userId 用户 ID
     * @return 去重后的菜单列表
     */
    @Select("""
            SELECT DISTINCT m.*
            FROM sys_menu m
            INNER JOIN sys_role_menu rm ON rm.menu_id = m.id
            INNER JOIN sys_role r ON r.id = rm.role_id
            INNER JOIN sys_user_role ur ON ur.role_id = r.id
            WHERE ur.user_id = #{userId}
              AND r.deleted = 0
              AND r.status = 1
              AND m.deleted = 0
              AND m.status = 1
            ORDER BY m.sort_order ASC, m.id ASC
            """)
    List<SysMenu> selectEnabledMenusByUserId(@Param("userId") Long userId);

    /**
     * 查询全部启用菜单（含隐藏与按钮，供菜单管理只读接口使用）。
     *
     * @return 菜单列表
     */
    @Select("""
            SELECT m.*
            FROM sys_menu m
            WHERE m.deleted = 0
              AND m.status = 1
            ORDER BY m.sort_order ASC, m.id ASC
            """)
    List<SysMenu> selectAllEnabledMenus();

    /**
     * 查询用户经启用角色获授的权限标识（非空且去空白），按字典序返回。
     *
     * @param userId 用户 ID
     * @return 权限标识列表
     */
    @Select("""
            SELECT DISTINCT m.permission
            FROM sys_menu m
            INNER JOIN sys_role_menu rm ON rm.menu_id = m.id
            INNER JOIN sys_role r ON r.id = rm.role_id
            INNER JOIN sys_user_role ur ON ur.role_id = r.id
            WHERE ur.user_id = #{userId}
              AND r.deleted = 0
              AND r.status = 1
              AND m.deleted = 0
              AND m.status = 1
              AND m.permission IS NOT NULL
              AND TRIM(m.permission) <> ''
            ORDER BY m.permission ASC
            """)
    List<String> selectPermissionsByUserId(@Param("userId") Long userId);
}