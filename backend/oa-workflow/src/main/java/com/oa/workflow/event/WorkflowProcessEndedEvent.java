package com.oa.workflow.event;

import java.time.Instant;

/**
 * 流程进入终态事件（Task5.5）：由 {@code WorkflowService} 在流程真正结束（审批全部通过、驳回终止、发起人撤回）
 * 的同一事务内同步发布，供业务模块的审批回调监听器自动更新业务单据状态、年假余额与归档时间。
 *
 * <p>只在流程进入终态时发布；审批通过但流程仍在运行（仍有后续节点/会签人）或驳回到中间节点时不会发布。
 * 监听器与流程命令处于同一数据库事务：监听器抛出异常会使流程命令与业务状态更新整体回滚。</p>
 *
 * @param processInstanceId    流程实例 ID
 * @param processDefinitionId  流程定义 ID（含版本）
 * @param processDefinitionKey 流程定义 key（如 leaveFlow/expenseFlow/purchaseFlow/sealFlow）
 * @param businessKey          业务标识（各业务单号 applyNo）
 * @param formKey              表单标识（来自工作流业务绑定，可为 null）
 * @param businessType         业务类型（来自工作流业务绑定，可为 null）
 * @param finalStatus          流程终态：{@code COMPLETED}/{@code REJECTED}/{@code WITHDRAWN}
 * @param action               触发终态的命令：{@code START}/{@code APPROVE}/{@code REJECT}/{@code WITHDRAW}
 * @param operatorId           触发终态的操作人用户 ID（流程发起人或最终审批人）
 * @param occurredAt           终态发生时间
 */
public record WorkflowProcessEndedEvent(
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String businessKey,
        String formKey,
        String businessType,
        String finalStatus,
        String action,
        Long operatorId,
        Instant occurredAt) {
}