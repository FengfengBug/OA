package com.oa.boot.it.mapper;

import java.util.List;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.oa.common.datascope.DataPermission;
import com.oa.system.entity.SysUser;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 仅用于 MySQL 集成验证的数据权限测试 Mapper（测试源码，不进入生产包）。
 */
@Mapper
public interface DataScopeUserMapper {

    @DataPermission(table = "sys_user")
    @Select("""
            SELECT id, username, real_name, dept_id, created_by
            FROM sys_user
            WHERE deleted = 0 AND username LIKE 'it_dp_%'
            ORDER BY id ASC
            """)
    List<SysUser> selectScopedUsers();

    @DataPermission(table = "sys_user")
    @Select("""
            SELECT u.id, u.username, u.real_name, u.dept_id, u.created_by
            FROM sys_user u
            WHERE u.deleted = 0 AND u.username LIKE 'it_dp_%'
            ORDER BY u.id ASC
            """)
    List<SysUser> selectScopedUsersWithAlias();

    @DataPermission(table = "sys_user")
    @Select("""
            SELECT id, username, real_name, dept_id, created_by
            FROM sys_user
            WHERE deleted = 0 AND username LIKE 'it_dp_%'
            ORDER BY id ASC
            """)
    IPage<SysUser> selectScopedUserPage(IPage<SysUser> page);

    @DataPermission(table = "sys_user")
    @Update("""
            UPDATE sys_user
            SET remark = #{remark}
            WHERE deleted = 0 AND username LIKE 'it_dp_%'
            """)
    int updateScopedRemark(@Param("remark") String remark);

    @DataPermission(table = "sys_user")
    @InterceptorIgnore(dataPermission = "true")
    @Select("""
            SELECT id, username, real_name, dept_id, created_by
            FROM sys_user
            WHERE deleted = 0 AND username LIKE 'it_dp_%'
            ORDER BY id ASC
            """)
    List<SysUser> selectUsersIgnoringDataPermission();
}