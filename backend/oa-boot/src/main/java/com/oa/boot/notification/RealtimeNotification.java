package com.oa.boot.notification;

/**
 * 实时通知最终载荷（SSE {@code notification} 事件 data 字段）。
 *
 * @param id                   通知唯一标识，同时作为 SSE 事件 id 用于 Last-Event-ID 续传
 * @param type                 通知类型（与流程动作对应）
 * @param title                标题
 * @param description          描述
 * @param tone                 语义色调：info/success/warning/danger
 * @param occurredAt           发生时间（ISO-8601 UTC 字符串）
 * @param processInstanceId    流程实例 ID（可选）
 * @param processDefinitionKey 流程定义 key（可选）
 * @param businessKey          业务单据标识（可选）
 * @param taskId               任务 ID（可选）
 * @param taskName             任务名称（可选）
 * @param actionLabel          动作按钮文案（可选）
 * @param actionUrl            动作跳转路径（可选）
 */
public record RealtimeNotification(
        String id,
        String type,
        String title,
        String description,
        String tone,
        String occurredAt,
        String processInstanceId,
        String processDefinitionKey,
        String businessKey,
        String taskId,
        String taskName,
        String actionLabel,
        String actionUrl) {
}