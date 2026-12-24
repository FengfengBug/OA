package com.oa.boot.procurement;

import java.util.List;
import java.util.Optional;

import com.oa.business.procurement.spi.ProcurementEmployeeDirectory;
import com.oa.business.procurement.spi.ProcurementEmployeeProfile;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.springframework.stereotype.Component;

/**
 * 采购/用印业务组织目录端口的系统模块实现：基于 {@code sys_user}/{@code sys_dept}/{@code sys_role}。
 */
@Component
public class SystemProcurementEmployeeDirectory implements ProcurementEmployeeDirectory {

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;

    public SystemProcurementEmployeeDirectory(
            SysUserMapper userMapper, SysDeptMapper deptMapper, SysRoleMapper roleMapper) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
    }

    @Override
    public Optional<ProcurementEmployeeProfile> findActiveEmployee(long userId) {
        if (userId <= 0) {
            return Optional.empty();
        }
        SysUser user = userMapper.selectById(userId);
        if (!isActiveUser(user) || user.getDeptId() == null) {
            return Optional.empty();
        }
        SysDept dept = deptMapper.selectById(user.getDeptId());
        if (!isActiveDept(dept)) {
            return Optional.empty();
        }
        return Optional.of(new ProcurementEmployeeProfile(
                user.getId(), displayName(user), dept.getId(), dept.getDeptName()));
    }

    @Override
    public Optional<Long> findActiveDepartmentLeader(long deptId) {
        if (deptId <= 0) {
            return Optional.empty();
        }
        SysDept dept = deptMapper.selectById(deptId);
        if (!isActiveDept(dept) || dept.getLeaderUserId() == null || dept.getLeaderUserId() <= 0) {
            return Optional.empty();
        }
        return findActiveEmployee(dept.getLeaderUserId()).map(ProcurementEmployeeProfile::id);
    }

    @Override
    public List<Long> findActiveUserIdsByRoleCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return List.of();
        }
        List<Long> ids = roleMapper.selectActiveUserIdsByRoleCode(roleCode.trim());
        return ids == null ? List.of() : ids;
    }

    @Override
    public Optional<Long> findFirstActiveUserByRoleCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(roleMapper.selectFirstActiveUserIdByRoleCode(roleCode.trim()));
    }

    private static boolean isActiveUser(SysUser user) {
        return user != null
                && Integer.valueOf(1).equals(user.getStatus())
                && Integer.valueOf(0).equals(user.getDeleted());
    }

    private static boolean isActiveDept(SysDept dept) {
        return dept != null
                && Integer.valueOf(1).equals(dept.getStatus())
                && Integer.valueOf(0).equals(dept.getDeleted());
    }

    private static String displayName(SysUser user) {
        if (user.getRealName() != null && !user.getRealName().isBlank()) {
            return user.getRealName().trim();
        }
        if (user.getNickname() != null && !user.getNickname().isBlank()) {
            return user.getNickname().trim();
        }
        return user.getUsername();
    }
}