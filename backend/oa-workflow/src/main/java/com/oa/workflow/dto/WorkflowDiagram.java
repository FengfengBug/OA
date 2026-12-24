package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 流程实例流程图视图对象（Task4.6）：流程摘要 + 节点状态 + 连线流转状态，供前端 SVG 渲染。
 *
 * @param processInstanceId        流程实例 ID
 * @param processDefinitionId      流程定义 ID
 * @param processDefinitionKey     流程定义 key
 * @param processDefinitionName    流程定义名称（为空时回退流程定义 key）
 * @param processDefinitionVersion 流程定义版本号
 * @param businessKey              业务标识
 * @param formKey                  表单标识（流程变量 formKey，可为 null）
 * @param status                   流程状态：RUNNING / COMPLETED / WITHDRAWN / REJECTED
 * @param finished                 流程是否已结束
 * @param deleteReason             流程结束原因（撤回原因、驳回原因等，正常结束为 null）
 * @param initiatorId              发起人用户 ID
 * @param initiatorName            发起人展示名称（可为 null）
 * @param startedAt                流程启动时间（UTC）
 * @param endedAt                  流程结束时间（UTC，运行中为 null）
 * @param durationInMillis         流程耗时毫秒（运行中为 null）
 * @param activeNodeIds            当前活动节点 ID 列表（按 BPMN 模型顺序）
 * @param nodes                    BPMN 主流程节点列表（按模型顺序）
 * @param edges                    BPMN 主流程顺序流列表（按模型顺序）
 */
public record WorkflowDiagram(
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String processDefinitionName,
        Integer processDefinitionVersion,
        String businessKey,
        String formKey,
        String status,
        boolean finished,
        String deleteReason,
        String initiatorId,
        String initiatorName,
        Instant startedAt,
        Instant endedAt,
        Long durationInMillis,
        List<String> activeNodeIds,
        List<DiagramNode> nodes,
        List<DiagramEdge> edges) {

    public WorkflowDiagram {
        activeNodeIds = activeNodeIds == null ? List.of() : List.copyOf(activeNodeIds);
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
        edges = edges == null ? List.of() : List.copyOf(edges);
    }
}