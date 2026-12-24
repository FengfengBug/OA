package com.oa.workflow.event;

import java.time.Instant;
import java.util.List;

/**
 * 工作流实时通知事件（Task6.5）。
 *
 * <p>与 {@link WorkflowProcessEndedEvent} 不同，本事件在审批命令事务提交后发布，
 * 仅用于向目标用户推送当前会话的 SSE 实时提醒，不参与业务状态回写；
 * 推送失败不会回滚已提交的业务操作。</p>
 *
 * @param type               通知类型
 * @param processInstanceId  流程实例 ID
 * @param processDefinitionKey 流程定义 key
 * @param businessKey        业务单据标识
 * @param taskId             关联任务 ID（流程级事件为空）
 * @param taskName           关联任务名称（流程级事件为空）
 * @param actorId            触发动作的用户 ID
 * @param actorName          触发动作的用户显示名
 * @param recipientUserIds   通知接收人用户 ID 列表
 * @param comment            动作说明或催办/抄送留言（可选）
 * @param urgeCount          累计催办次数（仅催办事件）
 * @param occurredAt         事件发生时间
 */
public record WorkflowNotificationEvent(
        WorkflowNotificationType type,
        String processInstanceId,
        String processDefinitionKey,
        String businessKey,
        String taskId,
        String taskName,
        Long actorId,
        String actorName,
        List<Long> recipientUserIds,
        String comment,
        Integer urgeCount,
        Instant occurredAt) {

    public WorkflowNotificationEvent {
        recipientUserIds = recipientUserIds == null ? List.of() : List.copyOf(recipientUserIds);
    }
}