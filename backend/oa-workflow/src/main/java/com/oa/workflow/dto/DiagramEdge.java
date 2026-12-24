package com.oa.workflow.dto;

import java.time.Instant;

/**
 * 流程图连线（顺序流）视图对象（Task4.6），供前端 SVG 流程图渲染流转路径。
 *
 * @param edgeId              BPMN 顺序流 ID
 * @param sourceRef           源节点 ID
 * @param targetRef           目标节点 ID
 * @param name                连线名称（可为 null）
 * @param conditionExpression 条件表达式原始文本（仅为条件分支时存在，可为 null）
 * @param defaultFlow         是否为源网关的默认分支
 * @param status              连线状态：TAKEN（已流转）/ NOT_TAKEN（未流转）
 * @param traversedCount      历史流转次数
 * @param lastTraversedAt     最近一次流转时间（UTC，未流转为 null）
 */
public record DiagramEdge(
        String edgeId,
        String sourceRef,
        String targetRef,
        String name,
        String conditionExpression,
        boolean defaultFlow,
        String status,
        int traversedCount,
        Instant lastTraversedAt) {
}