package com.oa.boot.workflow;

import java.util.List;
import java.util.Optional;

import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;
import com.oa.workflow.spi.WorkflowUserDirectory;
import com.oa.workflow.spi.WorkflowUserProfile;
import org.springframework.stereotype.Component;

/**
 * 基于 OA 系统表（{@code sys_user}/{@code sys_role}）的流程参与人校验与画像实现。
 *
 * <p>只返回未删除（{@code deleted=0}）且启用（{@code status=1}）的用户；角色编码来自启用角色，
 * 不含任何密码字段。</p>
 */
@Component
public class SystemWorkflowUserDirectory implements WorkflowUserDirectory {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;

    public SystemWorkflowUserDirectory(SysUserMapper userMapper, SysRoleMapper roleMapper) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
    }

    @Override
    public Optional<WorkflowUserProfile> findActiveUser(long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null
                || !Integer.valueOf(1).equals(user.getStatus())
                || !Integer.valueOf(0).equals(user.getDeleted())) {
            return Optional.empty();
        }
        List<String> roleCodes = roleMapper.selectRoleCodesByUserId(userId);
        return Optional.of(new WorkflowUserProfile(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                user.getDeptId(),
                roleCodes == null ? List.of() : roleCodes));
    }
}