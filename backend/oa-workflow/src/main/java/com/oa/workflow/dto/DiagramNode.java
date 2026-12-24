package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 流程图节点视图对象（Task4.6），供前端 SVG 流程图渲染节点状态。
 *
 * @param nodeId             BPMN 节点 ID
 * @param name               节点名称（为空时回退节点 ID）
 * @param type               规范化节点类型，如 START_EVENT / END_EVENT / USER_TASK / EXCLUSIVE_GATEWAY 等
 * @param category           节点分类：EVENT / TASK / GATEWAY / OTHER
 * @param status             节点状态：NOT_STARTED / ACTIVE / COMPLETED / TERMINATED
 * @param reached            是否已到达（状态不为 NOT_STARTED）
 * @param visitCount         历史进入该节点的次数（驳回回退/循环会累加）
 * @param assigneeId         当前活动任务办理人 ID；无活动任务时为最近一次历史办理人 ID
 * @param ownerId            当前活动任务的委派原办理人 ID（无委派时为 null）
 * @param activeTaskIds      该节点当前活动任务 ID 列表（按创建时间升序）
 * @param firstStartedAt     首次进入节点时间（UTC）
 * @param lastStartedAt      最近一次进入节点时间（UTC）
 * @param lastEndedAt        最近一次离开节点时间（UTC；活动节点为 null）
 * @param durationInMillis   已完成访问的累计耗时毫秒（不含仍在进行的访问）
 * @param deleteReason       最近一次访问异常的删除原因（如撤回/驳回终止/边界事件取消，可为 null）
 */
public record DiagramNode(
        String nodeId,
        String name,
        String type,
        String category,
        String status,
        boolean reached,
        int visitCount,
        String assigneeId,
        String ownerId,
        List<String> activeTaskIds,
        Instant firstStartedAt,
        Instant lastStartedAt,
        Instant lastEndedAt,
        long durationInMillis,
        String deleteReason) {

    public DiagramNode {
        activeTaskIds = activeTaskIds == null ? List.of() : List.copyOf(activeTaskIds);
    }
}