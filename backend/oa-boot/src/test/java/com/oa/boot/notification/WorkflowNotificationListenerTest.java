package com.oa.boot.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.oa.workflow.event.WorkflowNotificationEvent;
import com.oa.workflow.event.WorkflowNotificationType;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 工作流通知监听器单元测试：事件翻译、接收人去重/跳过操作人、异常隔离。
 */
class WorkflowNotificationListenerTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");

    @Test
    void mapsTaskEventsToChineseDrafts() {
        WorkflowNotificationListener listener = listener(new RecordingHub(new NotificationProperties()));

        NotificationDraft created = listener.toDraft(event(
                WorkflowNotificationType.TASK_CREATED, "leaveFlow", "LV-20261224-1", "部门审批",
                "周儒垚", null, null));
        assertNotNull(created);
        assertEquals("TASK_CREATED", created.type());
        assertEquals("新待办 · 请假申请", created.title());
        assertEquals("info", created.tone());
        assertTrue(created.description().contains("周儒垚 将「部门审批」分配给你"));
        assertTrue(created.description().contains("LV-20261224-1"));
        assertEquals("前往审批中心", created.actionLabel());
        assertEquals("/approvals", created.actionUrl());
        assertEquals("pid-1", created.processInstanceId());
        assertEquals("task-1", created.taskId());

        NotificationDraft returned = listener.toDraft(event(
                WorkflowNotificationType.TASK_RETURNED, "expenseFlow", "EX-1", "部门审批", "周儒垚", null, null));
        assertNotNull(returned);
        assertEquals("驳回重办 · 费用报销", returned.title());
        assertEquals("warning", returned.tone());
        assertTrue(returned.description().contains("退回给你"));

        NotificationDraft transferred = listener.toDraft(event(
                WorkflowNotificationType.TASK_TRANSFERRED, "purchaseFlow", "PO-1", "财务会签", "周儒垚", null, null));
        assertNotNull(transferred);
        assertEquals("任务转办 · 采购申请", transferred.title());
        assertTrue(transferred.description().contains("转办给你"));

        NotificationDraft addedSign = listener.toDraft(event(
                WorkflowNotificationType.TASK_ADDED_SIGN, "sealFlow", "SE-1", "总经理审批", "周儒垚", null, null));
        assertNotNull(addedSign);
        assertEquals("加签待办 · 用印申请", addedSign.title());
        assertTrue(addedSign.description().contains("加入「总经理审批」加签"));

        NotificationDraft delegated = listener.toDraft(event(
                WorkflowNotificationType.TASK_DELEGATED, "leaveFlow", "LV-1", "部门审批", "周儒垚", null, null));
        assertNotNull(delegated);
        assertEquals("任务委派 · 请假申请", delegated.title());
        assertTrue(delegated.description().contains("委派给你"));
        assertTrue(delegated.description().contains("退回原办理人确认"));

        NotificationDraft delegationReturned = listener.toDraft(event(
                WorkflowNotificationType.TASK_DELEGATION_RETURNED, "leaveFlow", "LV-1", "部门审批", "周儒垚",
                null, null));
        assertNotNull(delegationReturned);
        assertEquals("委派已处理 · 请假申请", delegationReturned.title());
        assertEquals("warning", delegationReturned.tone());
        assertTrue(delegationReturned.description().contains("已完成委派任务"));
    }

    @Test
    void mapsUrgeCcAndProcessEndedEvents() {
        WorkflowNotificationListener listener = listener(new RecordingHub(new NotificationProperties()));

        NotificationDraft urged = listener.toDraft(event(
                WorkflowNotificationType.TASK_URGED, "leaveFlow", "LV-1", "部门审批", "发起人", "请尽快处理", 2));
        assertNotNull(urged);
        assertEquals("催办提醒 · 请假申请", urged.title());
        assertEquals("warning", urged.tone());
        assertTrue(urged.description().contains("累计 2 次"));
        assertTrue(urged.description().contains("请尽快处理"));

        String longComment = "请尽快审批，".repeat(30);
        NotificationDraft longUrged = listener.toDraft(event(
                WorkflowNotificationType.TASK_URGED, "leaveFlow", "LV-1", "部门审批", "发起人", longComment, 1));
        assertNotNull(longUrged);
        assertTrue(longUrged.description().contains("…"));
        assertTrue(longUrged.description().length() < 180);

        NotificationDraft noCommentUrged = listener.toDraft(event(
                WorkflowNotificationType.TASK_URGED, "leaveFlow", "LV-1", "部门审批", "发起人", null, null));
        assertNotNull(noCommentUrged);
        assertTrue(noCommentUrged.description().contains("累计 1 次"));

        NotificationDraft cc = listener.toDraft(event(
                WorkflowNotificationType.PROCESS_CC, "expenseFlow", "EX-1", null, "周儒垚", "请知悉并协助", null));
        assertNotNull(cc);
        assertEquals("流程抄送 · 费用报销", cc.title());
        assertTrue(cc.description().contains("抄送给你：「请知悉并协助」"));

        NotificationDraft ccWithoutComment = listener.toDraft(event(
                WorkflowNotificationType.PROCESS_CC, "expenseFlow", null, null, null, null, null));
        assertNotNull(ccWithoutComment);
        assertTrue(ccWithoutComment.description().startsWith("系统 将 费用报销 抄送给你"));
        assertEquals("info", ccWithoutComment.tone());

        NotificationDraft completed = listener.toDraft(event(
                WorkflowNotificationType.PROCESS_COMPLETED, "expenseFlow", "EX-1", null, "周儒垚", null, null));
        assertNotNull(completed);
        assertEquals("审批通过 · 费用报销", completed.title());
        assertEquals("success", completed.tone());
        assertEquals("查看审批中心", completed.actionLabel());
        assertTrue(completed.description().contains("已全部审批通过"));

        NotificationDraft rejected = listener.toDraft(event(
                WorkflowNotificationType.PROCESS_REJECTED, "purchaseFlow", "PO-1", null, "周儒垚", null, null));
        assertNotNull(rejected);
        assertEquals("申请被驳回 · 采购申请", rejected.title());
        assertEquals("warning", rejected.tone());

        NotificationDraft withdrawn = listener.toDraft(event(
                WorkflowNotificationType.PROCESS_WITHDRAWN, "sealFlow", "SE-1", null, "谢雨峰", null, null));
        assertNotNull(withdrawn);
        assertEquals("申请已撤回 · 用印申请", withdrawn.title());
        assertEquals("info", withdrawn.tone());
    }

    @Test
    void fallsBackForUnknownOrMissingProcessAndTaskNames() {
        WorkflowNotificationListener listener = listener(new RecordingHub(new NotificationProperties()));

        NotificationDraft unknown = listener.toDraft(new WorkflowNotificationEvent(
                WorkflowNotificationType.TASK_CREATED, "pid-1", "customFlow", null,
                "task-1", null, 1L, null, List.of(2L), null, null, NOW));
        assertNotNull(unknown);
        assertEquals("新待办 · customFlow", unknown.title());
        assertTrue(unknown.description().contains("系统 将「当前任务」分配给你，请及时处理。"));

        NotificationDraft missing = listener.toDraft(new WorkflowNotificationEvent(
                WorkflowNotificationType.TASK_CREATED, "pid-1", null, null,
                "task-1", " ", 1L, " ", List.of(2L), null, null, NOW));
        assertNotNull(missing);
        assertEquals("新待办 · 审批流程", missing.title());
        assertTrue(missing.description().contains("系统 将「当前任务」分配给你"));
    }

    @Test
    void dispatchesToDeduplicatedRecipientsSkippingActorAndContinuingAfterFailure() {
        RecordingHub hub = new RecordingHub(new NotificationProperties());
        hub.failingUsers.add(4L);
        WorkflowNotificationListener listener = listener(hub);
        WorkflowNotificationEvent event = new WorkflowNotificationEvent(
                WorkflowNotificationType.TASK_ADDED_SIGN, "pid-1", "leaveFlow", "LV-1",
                "task-1", "部门审批", 2L, "周儒垚",
                List.of(3L, 3L, 2L, 0L, -1L, 4L, 5L, 0L), "请协助审批", null, NOW);

        listener.onWorkflowNotification(event);

        assertEquals(List.of(3L, 5L), hub.deliveredUsers());
        assertEquals(2, hub.deliveries.size());
        assertEquals("加签待办 · 请假申请", hub.deliveries.getFirst().draft().title());
    }

    @Test
    void ignoresNullEventOrEmptyRecipients() {
        RecordingHub hub = new RecordingHub(new NotificationProperties());
        WorkflowNotificationListener listener = listener(hub);

        listener.onWorkflowNotification(null);
        listener.onWorkflowNotification(new WorkflowNotificationEvent(
                null, "pid-1", "leaveFlow", "LV-1", "task-1", "部门审批", 2L, "周儒垚",
                List.of(3L), null, null, NOW));
        listener.onWorkflowNotification(new WorkflowNotificationEvent(
                WorkflowNotificationType.TASK_CREATED, "pid-1", "leaveFlow", "LV-1", "task-1", "部门审批",
                2L, "周儒垚", List.of(), null, null, NOW));
        listener.onWorkflowNotification(new WorkflowNotificationEvent(
                WorkflowNotificationType.TASK_CREATED, "pid-1", "leaveFlow", "LV-1", "task-1", "部门审批",
                2L, "周儒垚", List.of(2L), null, null, NOW));

        assertTrue(hub.deliveries.isEmpty());
    }

    private WorkflowNotificationListener listener(RecordingHub hub) {
        return new WorkflowNotificationListener(hub);
    }

    private WorkflowNotificationEvent event(WorkflowNotificationType type, String processKey, String businessKey,
            String taskName, String actorName, String comment, Integer urgeCount) {
        return new WorkflowNotificationEvent(
                type, "pid-1", processKey, businessKey, "task-1", taskName, 1L, actorName,
                List.of(2L), comment, urgeCount, NOW);
    }

    private static final class RecordingHub extends RealtimeNotificationHub {
        private final List<Delivery> deliveries = new ArrayList<>();
        private final Set<Long> failingUsers = ConcurrentHashMap.newKeySet();

        private RecordingHub(NotificationProperties properties) {
            super(properties, new JsonMapper());
        }

        @Override
        public RealtimeNotification publish(long userId, NotificationDraft draft) {
            if (failingUsers.contains(userId)) {
                throw new IllegalStateException("模拟推送失败");
            }
            deliveries.add(new Delivery(userId, draft));
            return null;
        }

        private List<Long> deliveredUsers() {
            return deliveries.stream().map(Delivery::userId).toList();
        }
    }

    private record Delivery(long userId, NotificationDraft draft) {
    }
}