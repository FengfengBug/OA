package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 抄送流程命令响应。
 *
 * @param action               动作：固定为 CC
 * @param processInstanceId    流程实例 ID
 * @param processDefinitionId  流程定义 ID
 * @param processDefinitionKey 流程定义 key
 * @param businessKey          业务标识
 * @param operatorId           抄送操作人用户 ID
 * @param ccUserIds            本次请求的全部抄送接收人用户 ID（去重后顺序）
 * @param newlyCcUserIds       本次新写入的抄送接收人用户 ID（已抄送过的接收人不重复写入）
 * @param activeTaskIds        操作后流程实例仍处于活动状态的任务 ID 列表
 * @param comment              抄送说明（未填写时为 null）
 * @param operatedAt           操作完成时间（UTC；幂等重放时为首次执行时间）
 * @param idempotentReplay     是否为幂等重放或已抄送过的自然幂等结果
 */
public record WorkflowCcResult(
        String action,
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String businessKey,
        String operatorId,
        List<String> ccUserIds,
        List<String> newlyCcUserIds,
        List<String> activeTaskIds,
        String comment,
        Instant operatedAt,
        boolean idempotentReplay) {

    public WorkflowCcResult {
        ccUserIds = ccUserIds == null ? List.of() : List.copyOf(ccUserIds);
        newlyCcUserIds = newlyCcUserIds == null ? List.of() : List.copyOf(newlyCcUserIds);
        activeTaskIds = activeTaskIds == null ? List.of() : List.copyOf(activeTaskIds);
    }
}