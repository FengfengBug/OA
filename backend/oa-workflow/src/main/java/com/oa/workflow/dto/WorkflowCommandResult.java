package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 工作流命令统一响应。
 *
 * @param action              动作：START / APPROVE / REJECT / WITHDRAW / TRANSFER / ADD_SIGN / DELEGATE / URGE
 * @param processInstanceId   流程实例 ID
 * @param processDefinitionId 流程定义 ID
 * @param processDefinitionKey 流程定义 key
 * @param businessKey         业务标识
 * @param taskId              本次命令针对的任务 ID（启动/撤回为 null）
 * @param taskDefinitionKey   本次命令针对的任务节点 key（启动/撤回为 null）
 * @param targetNode          驳回目标节点（仅带目标节点的驳回有值）
 * @param operatorId          本次操作人用户 ID 字符串
 * @param assignee            操作后任务办理人用户 ID（无任务或已结束时为 null 或完成人）
 * @param ownerId             Flowable 任务所有者（委派时为原办理人）
 * @param status              结果状态，取值见 docs/API.md §4.15
 * @param comment             本次操作填写的意见/原因/催办语（未填写为 null）
 * @param activeTaskIds       操作后流程实例仍处于活动状态的任务 ID 列表
 * @param pendingUserIds      加签场景下尚未同意的参与人用户 ID 列表
 * @param processEnded        操作后流程实例是否已结束
 * @param urgeCount           当前任务累计催办次数（非催办动作为 0）
 * @param idempotentReplay    是否为幂等重放结果
 * @param operatedAt          首次执行完成时间（UTC）
 */
public record WorkflowCommandResult(
        String action,
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String businessKey,
        String taskId,
        String taskDefinitionKey,
        String targetNode,
        String operatorId,
        String assignee,
        String ownerId,
        String status,
        String comment,
        List<String> activeTaskIds,
        List<String> pendingUserIds,
        boolean processEnded,
        int urgeCount,
        boolean idempotentReplay,
        Instant operatedAt) {

    public WorkflowCommandResult {
        activeTaskIds = activeTaskIds == null ? List.of() : List.copyOf(activeTaskIds);
        pendingUserIds = pendingUserIds == null ? List.of() : List.copyOf(pendingUserIds);
    }
}