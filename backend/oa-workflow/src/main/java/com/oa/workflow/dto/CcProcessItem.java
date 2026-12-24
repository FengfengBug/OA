package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 抄送我的流程视图对象。
 *
 * <p>每个流程实例只保留最近一次抄送给当前用户的记录；抄送记录基于 Flowable 历史评论，
 * 流程审批完成、撤回或驳回终止后仍可查询。</p>
 *
 * @param processInstanceId     流程实例 ID
 * @param processDefinitionId   流程定义 ID
 * @param processDefinitionKey  流程定义 key
 * @param processDefinitionName 流程定义名称（为空时回退流程定义 key）
 * @param processDefinitionVersion 流程定义版本号
 * @param businessKey           业务标识
 * @param formKey               表单标识（流程变量 formKey，可为 null）
 * @param initiatorId           流程发起人用户 ID
 * @param initiatorName         流程发起人展示名称（可为 null）
 * @param status                流程状态：RUNNING / COMPLETED / WITHDRAWN / REJECTED
 * @param finished              流程是否已结束
 * @param deleteReason          流程结束原因（正常结束为 null）
 * @param startTime             流程启动时间（UTC）
 * @param endTime               流程结束时间（UTC，运行中为 null）
 * @param durationInMillis      流程耗时（毫秒，运行中为 null）
 * @param activeTaskIds         当前活动任务 ID 列表（按创建时间升序）
 * @param activeTaskNames       当前活动任务名称列表（与 activeTaskIds 顺序一致）
 * @param ccFromId              抄送人用户 ID
 * @param ccMessage             抄送说明（未填写时为“抄送”）
 * @param ccAt                  抄送时间（UTC）
 */
public record CcProcessItem(
        String processInstanceId,
        String processDefinitionId,
        String processDefinitionKey,
        String processDefinitionName,
        Integer processDefinitionVersion,
        String businessKey,
        String formKey,
        String initiatorId,
        String initiatorName,
        String status,
        boolean finished,
        String deleteReason,
        Instant startTime,
        Instant endTime,
        Long durationInMillis,
        List<String> activeTaskIds,
        List<String> activeTaskNames,
        String ccFromId,
        String ccMessage,
        Instant ccAt) {

    public CcProcessItem {
        activeTaskIds = activeTaskIds == null ? List.of() : List.copyOf(activeTaskIds);
        activeTaskNames = activeTaskNames == null ? List.of() : List.copyOf(activeTaskNames);
    }
}