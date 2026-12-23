package com.oa.system.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.system.entity.SysRole;

/**
 * 角色 Mapper。
 */
public interface SysRoleMapper extends BaseMapper<SysRole> {

    /**
     * 查询用户拥有的启用角色编码，按角色排序值升序返回。
     *
     * @param userId 用户 ID
     * @return 角色编码列表（如 ADMIN、DEPT_MANAGER）
     */
    @Select("""
            SELECT r.role_code
            FROM sys_role r
            INNER JOIN sys_user_role ur ON ur.role_id = r.id
            WHERE ur.user_id = #{userId}
              AND r.deleted = 0
              AND r.status = 1
            ORDER BY r.sort_order ASC, r.id ASC
            """)
    List<String> selectRoleCodesByUserId(@Param("userId") Long userId);

    /**
     * 查询用户拥有的启用角色的数据权限范围编码，按角色排序值升序返回。
     *
     * @param userId 用户 ID
     * @return {@code sys_role.data_scope} 列表（1 本人 / 2 本部门 / 3 本部门及下级 / 4 全公司）
     */
    @Select("""
            SELECT r.data_scope
            FROM sys_role r
            INNER JOIN sys_user_role ur ON ur.role_id = r.id
            WHERE ur.user_id = #{userId}
              AND r.deleted = 0
              AND r.status = 1
            ORDER BY r.sort_order ASC, r.id ASC
            """)
    List<Integer> selectDataScopesByUserId(@Param("userId") Long userId);
}