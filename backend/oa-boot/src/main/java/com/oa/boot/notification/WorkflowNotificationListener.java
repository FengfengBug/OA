package com.oa.boot.notification;

import java.util.LinkedHashSet;

import com.oa.workflow.event.WorkflowNotificationEvent;
import com.oa.workflow.event.WorkflowNotificationType;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 工作流实时通知监听器（Task6.5）：把审批动作事件翻译为中文通知草稿并投递到 SSE Hub。
 *
 * <p>监听器永远不向调用方抛出异常，避免实时提醒故障影响已提交的审批事务；
 * 与业务终态回调监听器分离，后者仍保持同事务同步语义。</p>
 */
@Component
public class WorkflowNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(WorkflowNotificationListener.class);
    private static final String APPROVALS_PATH = "/approvals";
    private static final int COMMENT_SNIPPET_LENGTH = 80;

    private final RealtimeNotificationHub hub;

    public WorkflowNotificationListener(RealtimeNotificationHub hub) {
        this.hub = hub;
    }

    @EventListener
    public void onWorkflowNotification(WorkflowNotificationEvent event) {
        if (event == null || event.type() == null || event.recipientUserIds() == null
                || event.recipientUserIds().isEmpty()) {
            return;
        }
        NotificationDraft draft = toDraft(event);
        if (draft == null) {
            return;
        }
        LinkedHashSet<Long> recipients = new LinkedHashSet<>();
        for (Long userId : event.recipientUserIds()) {
            if (userId == null || userId <= 0 || userId.equals(event.actorId()) || !recipients.add(userId)) {
                continue;
            }
            try {
                hub.publish(userId, draft);
            } catch (RuntimeException ex) {
                log.warn("实时通知投递失败: userId={}, type={}, reason={}",
                        userId, event.type(), ex.getMessage());
            }
        }
    }

    NotificationDraft toDraft(WorkflowNotificationEvent event) {
        if (event == null || event.type() == null) {
            return null;
        }
        String processName = processName(event.processDefinitionKey());
        String taskName = taskName(event.taskName());
        String actor = actorName(event.actorName());
        String suffix = businessSuffix(event.businessKey());
        WorkflowNotificationType type = event.type();
        return switch (type) {
            case TASK_CREATED -> draft(type, "info",
                    "新待办 · " + processName,
                    actor + " 将「" + taskName + "」分配给你" + suffix + "，请及时处理。",
                    event, "前往审批中心");
            case TASK_RETURNED -> draft(type, "warning",
                    "驳回重办 · " + processName,
                    actor + " 将「" + taskName + "」退回给你" + suffix + "，请重新处理。",
                    event, "前往审批中心");
            case TASK_TRANSFERRED -> draft(type, "info",
                    "任务转办 · " + processName,
                    actor + " 将「" + taskName + "」转办给你" + suffix + "，请及时处理。",
                    event, "前往审批中心");
            case TASK_ADDED_SIGN -> draft(type, "info",
                    "加签待办 · " + processName,
                    actor + " 将你加入「" + taskName + "」加签" + suffix + "，请参与审批。",
                    event, "前往审批中心");
            case TASK_DELEGATED -> draft(type, "info",
                    "任务委派 · " + processName,
                    actor + " 将「" + taskName + "」委派给你" + suffix + "，处理完成后将退回原办理人确认。",
                    event, "前往审批中心");
            case TASK_DELEGATION_RETURNED -> draft(type, "warning",
                    "委派已处理 · " + processName,
                    actor + " 已完成委派任务「" + taskName + "」" + suffix + "，请确认处理结果。",
                    event, "前往审批中心");
            case TASK_URGED -> draft(type, "warning",
                    "催办提醒 · " + processName,
                    urgeDescription(actor, taskName, suffix, event),
                    event, "前往审批中心");
            case PROCESS_CC -> draft(type, "info",
                    "流程抄送 · " + processName,
                    actor + " 将 " + processName + suffix + " 抄送给你" + ccComment(event.comment()),
                    event, "前往审批中心");
            case PROCESS_COMPLETED -> draft(type, "success",
                    "审批通过 · " + processName,
                    processName + suffix + " 已全部审批通过。",
                    event, "查看审批中心");
            case PROCESS_REJECTED -> draft(type, "warning",
                    "申请被驳回 · " + processName,
                    processName + suffix + " 已被驳回，请前往审批中心查看详情。",
                    event, "查看审批中心");
            case PROCESS_WITHDRAWN -> draft(type, "info",
                    "申请已撤回 · " + processName,
                    processName + suffix + " 已由发起人撤回。",
                    event, "查看审批中心");
        };
    }

    private NotificationDraft draft(WorkflowNotificationType type, String tone, String title,
            String description, WorkflowNotificationEvent event, String actionLabel) {
        return new NotificationDraft(
                type.name(),
                title,
                description,
                tone,
                event.processInstanceId(),
                event.processDefinitionKey(),
                event.businessKey(),
                event.taskId(),
                event.taskName(),
                actionLabel,
                APPROVALS_PATH);
    }

    private String urgeDescription(String actor, String taskName, String suffix, WorkflowNotificationEvent event) {
        int count = event.urgeCount() == null ? 1 : Math.max(1, event.urgeCount());
        String comment = trimToNull(event.comment());
        if (comment == null) {
            return actor + " 催办了「" + taskName + "」" + suffix + "（累计 " + count + " 次），请尽快处理。";
        }
        return actor + " 催办了「" + taskName + "」" + suffix + "（累计 " + count + " 次）：「"
                + snippet(comment) + "」，请尽快处理。";
    }

    private String ccComment(String comment) {
        String trimmed = trimToNull(comment);
        if (trimmed == null) {
            return "，请知悉。";
        }
        return "：「" + snippet(trimmed) + "」。";
    }

    private String actorName(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? "系统" : trimmed;
    }

    private String taskName(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? "当前任务" : trimmed;
    }

    private String processName(String processDefinitionKey) {
        if (processDefinitionKey == null || processDefinitionKey.isBlank()) {
            return "审批流程";
        }
        return switch (processDefinitionKey.trim()) {
            case "leaveFlow", "leave" -> "请假申请";
            case "expenseFlow", "expense" -> "费用报销";
            case "purchaseFlow", "purchase" -> "采购申请";
            case "sealFlow", "seal" -> "用印申请";
            default -> processDefinitionKey.trim();
        };
    }

    private String businessSuffix(String businessKey) {
        String trimmed = trimToNull(businessKey);
        return trimmed == null ? "" : "（单号 " + trimmed + "）";
    }

    private String snippet(String value) {
        if (value.length() <= COMMENT_SNIPPET_LENGTH) {
            return value;
        }
        return value.substring(0, COMMENT_SNIPPET_LENGTH) + "…";
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}