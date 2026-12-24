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

    /**
     * 按启用角色编码查询首个启用用户 ID（按用户 ID 升序），用于请假流程总经理审批人等角色解析。
     *
     * @param roleCode 角色编码（如 GM）
     * @return 用户 ID；角色或用户不存在时返回 null
     */
    @Select("""
            SELECT u.id
            FROM sys_user u
            INNER JOIN sys_user_role ur ON ur.user_id = u.id
            INNER JOIN sys_role r ON r.id = ur.role_id
            WHERE r.role_code = #{roleCode}
              AND r.status = 1
              AND r.deleted = 0
              AND u.status = 1
              AND u.deleted = 0
            ORDER BY u.id ASC
            LIMIT 1
            """)
    Long selectFirstActiveUserIdByRoleCode(@Param("roleCode") String roleCode);

    /**
     * 按启用角色编码查询全部启用用户 ID（按用户 ID 升序、去重），用于采购/用印流程财务多实例会签审批人集合解析。
     *
     * @param roleCode 角色编码（如 FINANCE）
     * @return 启用用户 ID 列表（可能为空）
     */
    @Select("""
            SELECT DISTINCT u.id
            FROM sys_user u
            INNER JOIN sys_user_role ur ON ur.user_id = u.id
            INNER JOIN sys_role r ON r.id = ur.role_id
            WHERE r.role_code = #{roleCode}
              AND r.status = 1
              AND r.deleted = 0
              AND u.status = 1
              AND u.deleted = 0
            ORDER BY u.id ASC
            """)
    List<Long> selectActiveUserIdsByRoleCode(@Param("roleCode") String roleCode);
}