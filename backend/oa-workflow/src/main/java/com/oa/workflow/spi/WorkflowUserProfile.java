package com.oa.workflow.spi;

import java.util.List;

/**
 * 流程参与人画像（仅包含工作流运行期需要的字段，不包含密码等敏感信息）。
 *
 * @param id         OA 用户 ID
 * @param username   登录账号
 * @param realName   真实姓名（可能为空）
 * @param deptId     所属部门 ID（可能为空）
 * @param roleCodes  启用角色编码列表（按角色排序值升序）
 */
public record WorkflowUserProfile(
        Long id,
        String username,
        String realName,
        Long deptId,
        List<String> roleCodes) {

    public WorkflowUserProfile {
        roleCodes = roleCodes == null ? List.of() : List.copyOf(roleCodes);
    }
}