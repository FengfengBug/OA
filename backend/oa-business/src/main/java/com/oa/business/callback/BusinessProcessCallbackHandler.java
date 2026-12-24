package com.oa.business.callback;

import com.oa.workflow.event.WorkflowProcessEndedEvent;

/**
 * 业务审批回调处理器 SPI（Task5.5）。
 *
 * <p>每种业务单据（请假/报销/采购/用印）实现一个处理器，由 {@link WorkflowBusinessCallbackListener}
 * 在流程终态事件发布时同步调用；处理器运行在流程命令的同一数据库事务中，失败会回滚整个流程命令。</p>
 */
public interface BusinessProcessCallbackHandler {

    /**
     * 判断本处理器是否负责该流程终态事件（按业务类型/表单标识/流程定义 key 匹配）。
     */
    boolean supports(WorkflowProcessEndedEvent event);

    /**
     * 处理流程终态：更新业务单据状态、年假余额或归档时间。
     */
    void handle(WorkflowProcessEndedEvent event);
}