package com.oa.workflow.dto;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 业务单据与流程实例绑定详情（含启动时流程变量快照）。
 *
 * @param id                   绑定记录 ID
 * @param businessKey          业务标识
 * @param businessType         业务类型
 * @param formKey              表单标识（可为 null）
 * @param processDefinitionId  流程定义 ID
 * @param processDefinitionKey 流程定义 key
 * @param processInstanceId    流程实例 ID
 * @param processStatus        流程状态：RUNNING/COMPLETED/WITHDRAWN/REJECTED
 * @param finished             流程是否已结束
 * @param initiatorId          发起人用户 ID
 * @param initiatorName        发起人展示名
 * @param initiatorDeptId      发起人部门 ID（可为 null）
 * @param startedAt            流程启动时间（UTC）
 * @param finishedAt           流程结束时间（UTC，运行中为 null）
 * @param variables            启动时流程变量快照（标准变量 + 业务变量）
 */
public record BusinessBindingDetail(
        Long id,
        String businessKey,
        String businessType,
        String formKey,
        String processDefinitionId,
        String processDefinitionKey,
        String processInstanceId,
        String processStatus,
        boolean finished,
        String initiatorId,
        String initiatorName,
        String initiatorDeptId,
        Instant startedAt,
        Instant finishedAt,
        Map<String, Object> variables) {

    public BusinessBindingDetail {
        variables = variables == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }
}