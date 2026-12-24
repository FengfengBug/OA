package com.oa.workflow.dto;

import java.time.Instant;

/**
 * 流程流转记录视图对象（Task4.6），按时间正序展示流程从发起到当前的全部审批/流转动作。
 *
 * @param sequence       时间线序号（从 1 开始，按发生时间与记录 ID 升序）
 * @param recordId       业务审批记录 ID（biz_approval_record.id）
 * @param action         动作：START / APPROVE / REJECT / WITHDRAW / TRANSFER / ADD_SIGN / DELEGATE / URGE / CC
 * @param resultStatus   结果状态（如 RUNNING / APPROVED / COMPLETED / SIGN_PENDING / REJECTED_TO_NODE 等）
 * @param taskId         关联任务 ID（可为 null）
 * @param nodeId         关联 BPMN 节点 ID（任务节点 key；START 为开始节点；抄送/催办等可能为 null）
 * @param nodeName       关联节点名称（模型名称优先，回退任务名称或节点 ID）
 * @param operatorId     操作人用户 ID
 * @param targetUserId   目标用户 ID（转办/委派目标、加签参与人、抄送接收人，可为 null）
 * @param targetNode     驳回目标节点 ID（仅驳回到指定节点时有值）
 * @param targetNodeName 驳回目标节点名称（有 targetNode 时按模型名称解析，可为 null）
 * @param comment        有效意见/原因/说明文案（含默认文案，可为 null）
 * @param commentId      Flowable 评论 ID（可为 null）
 * @param occurredAt     操作发生时间（UTC）
 */
public record TransitionRecord(
        int sequence,
        long recordId,
        String action,
        String resultStatus,
        String taskId,
        String nodeId,
        String nodeName,
        String operatorId,
        String targetUserId,
        String targetNode,
        String targetNodeName,
        String comment,
        String commentId,
        Instant occurredAt) {
}