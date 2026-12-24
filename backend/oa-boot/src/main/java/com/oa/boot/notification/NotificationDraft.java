package com.oa.boot.notification;

/**
 * 实时通知草稿：由工作流通知监听器生成，尚未分配通知 ID 与发生时间。
 */
public record NotificationDraft(
        String type,
        String title,
        String description,
        String tone,
        String processInstanceId,
        String processDefinitionKey,
        String businessKey,
        String taskId,
        String taskName,
        String actionLabel,
        String actionUrl) {
}