package com.oa.workflow.dto;

import java.time.Instant;

/**
 * 我的已办审批记录视图对象。
 *
 * <p>数据来源为 Flowable 审批评论：仅统计当前用户实际执行的 {@code approve}（同意，含加签参与人同意与
 * 委派处理完成退回）与 {@code reject}（驳回）动作；转办、加签、委派、催办、撤回等操作不计入已办。</p>
 *
 * @param commentId            审批评论 ID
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
 * @param initiatorName        流程发起人展示名称（可为 null）
 * @param action               审批动作：APPROVE / REJECT
 * @param comment              审批意见（评论正文）
 * @param processStatus        流程当前状态：RUNNING / COMPLETED / WITHDRAWN / REJECTED
 * @param processFinished      流程是否已结束
 * @param operatedAt           审批操作时间（UTC）
 */
public record DoneTaskItem(
        String commentId,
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
        String action,
        String comment,
        String processStatus,
        boolean processFinished,
        Instant operatedAt) {
}