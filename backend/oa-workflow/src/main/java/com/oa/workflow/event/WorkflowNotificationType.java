package com.oa.workflow.event;

/**
 * 工作流实时通知事件类型（Task6.5）。
 *
 * <p>由 {@code WorkflowService} 在审批命令成功提交后发布，通知监听器将其映射为
 * 实时通知草稿并通过 SSE 推送至目标用户的当前会话。</p>
 */
public enum WorkflowNotificationType {

    /** 启动、同意或驳回退回到节点后产生的新待办任务 */
    TASK_CREATED,

    /** 驳回至目标节点后重新产生的待办任务 */
    TASK_RETURNED,

    /** 任务被转办给目标用户 */
    TASK_TRANSFERRED,

    /** 当前任务被加签给目标用户 */
    TASK_ADDED_SIGN,

    /** 任务被委派给目标用户 */
    TASK_DELEGATED,

    /** 被委派人处理完成，任务退回原办理人确认 */
    TASK_DELEGATION_RETURNED,

    /** 当前任务被催办 */
    TASK_URGED,

    /** 流程被抄送给目标用户 */
    PROCESS_CC,

    /** 流程全部审批通过 */
    PROCESS_COMPLETED,

    /** 流程被驳回并终止 */
    PROCESS_REJECTED,

    /** 流程被发起人撤回 */
    PROCESS_WITHDRAWN
}