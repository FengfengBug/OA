package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 驳回审批任务请求（请求体可省略）。
 *
 * @param targetNode 驳回目标节点（可选；指定时必须为当前流程定义中的用户任务节点 ID，
 *                   不指定则终止流程实例并保留驳回意见）
 * @param comment    驳回意见（可选）
 */
public record RejectTaskRequest(
        @Size(max = 128, message = "驳回目标节点长度不能超过 128")
        @Schema(description = "驳回目标节点（BPMN userTask id）；省略表示驳回并终止流程", example = "deptApprove")
        String targetNode,

        @Size(max = 1000, message = "驳回意见长度不能超过 1000")
        @Schema(description = "驳回意见（可选）", example = "金额需补充说明")
        String comment) {
}