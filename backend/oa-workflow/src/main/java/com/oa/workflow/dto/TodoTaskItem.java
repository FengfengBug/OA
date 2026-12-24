package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 我的待办任务视图对象。
 *
 * <p>待办口径与 {@code WorkflowService} 的可办理校验一致：当前办理人（普通、委派处理中、加签中的原办理人）
 * 以及加签参与人（未同意者）；已同意的加签人不再出现在待办中。委派处理中仅被委派人可见。</p>
 *
 * @param taskId               任务 ID
 * @param taskName             任务名称
 * @param taskDefinitionKey    任务节点 key
 * @param processInstanceId    流程实例 ID
 * @param processDefinitionId  流程定义 ID
 * @param processDefinitionKey 流程定义 key
 * @param processDefinitionName 流程定义名称（为空时回退流程定义 key）
 * @param businessKey          业务标识
 * @param formKey              表单标识（流程变量 formKey，可为 null）
 * @param initiatorId          流程发起人用户 ID
 * @param initiatorName        流程发起人展示名称（流程变量 initiatorName，可为 null）
 * @param assigneeId           当前任务办理人用户 ID
 * @param ownerId              任务所有者（委派时为原办理人，可为 null）
 * @param delegationState      委派状态：PENDING 表示委派处理中；普通任务为 null
 * @param addSignTask          是否为加签任务（存在加签参与人变量）
 * @param pendingUserIds       加签任务尚未同意的全部参与人用户 ID 列表（含原办理人）；非加签任务为空列表
 * @param urgeCount            当前任务累计催办次数
 * @param createdAt            任务创建时间（UTC）
 * @param dueDate              任务到期时间（UTC，可为 null）
 * @param suspended            任务是否因流程定义挂起而暂停办理
 */
public record TodoTaskItem(
        String taskId,
        String taskName,
        String taskDefinitionKey,
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String processDefinitionName,
        String businessKey,
        String formKey,
        String initiatorId,
        String initiatorName,
        String assigneeId,
        String ownerId,
        String delegationState,
        boolean addSignTask,
        List<String> pendingUserIds,
        int urgeCount,
        Instant createdAt,
        Instant dueDate,
        boolean suspended) {

    public TodoTaskItem {
        pendingUserIds = pendingUserIds == null ? List.of() : List.copyOf(pendingUserIds);
    }
}