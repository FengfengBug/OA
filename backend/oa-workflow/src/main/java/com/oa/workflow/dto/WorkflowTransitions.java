package com.oa.workflow.dto;

import java.util.List;

/**
 * 流程实例流转记录视图对象（Task4.6）：流程摘要 + 按时间正序的审批/流转动作时间线。
 *
 * @param processInstanceId     流程实例 ID
 * @param processDefinitionId   流程定义 ID
 * @param processDefinitionKey  流程定义 key
 * @param processDefinitionName 流程定义名称（为空时回退流程定义 key）
 * @param businessKey           业务标识
 * @param status                流程状态：RUNNING / COMPLETED / WITHDRAWN / REJECTED
 * @param finished              流程是否已结束
 * @param records               流转记录列表（按发生时间升序、记录 ID 升序）
 */
public record WorkflowTransitions(
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String processDefinitionName,
        String businessKey,
        String status,
        boolean finished,
        List<TransitionRecord> records) {

    public WorkflowTransitions {
        records = records == null ? List.of() : List.copyOf(records);
    }
}