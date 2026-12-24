package com.oa.business.callback;

import java.util.List;

import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批回调监听器（Task5.5）：监听 {@link WorkflowProcessEndedEvent}，同步分发到对应业务处理器。
 *
 * <p>事务边界：{@link Propagation#MANDATORY} 强制监听器只能运行在已存在的事务中（即
 * {@code WorkflowService} 审批/驳回/撤回/启动命令事务），处理器与 Flowable 任务完成、追踪表写入、
 * 业务单据状态与年假余额更新同提交、同回滚；任一处理器抛出异常都会回滚整个审批命令。</p>
 *
 * <p>事件只在流程进入终态（全部通过/驳回终止/撤回）时发布；事件未匹配任何处理器（例如通用工作流测试）
 * 时静默忽略；处理器内部对找不到业务单据或已非 RUNNING 的记录按幂等忽略。</p>
 */
@Component
public class WorkflowBusinessCallbackListener {

    private static final Logger log = LoggerFactory.getLogger(WorkflowBusinessCallbackListener.class);

    private final List<BusinessProcessCallbackHandler> handlers;

    public WorkflowBusinessCallbackListener(List<BusinessProcessCallbackHandler> handlers) {
        this.handlers = handlers == null ? List.of() : List.copyOf(handlers);
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void onProcessEnded(WorkflowProcessEndedEvent event) {
        if (event == null) {
            return;
        }
        for (BusinessProcessCallbackHandler handler : handlers) {
            if (handler.supports(event)) {
                handler.handle(event);
                return;
            }
        }
        log.debug("流程终态事件未匹配业务回调处理器: processInstanceId={}, businessType={}, formKey={}, processKey={}",
                event.processInstanceId(), event.businessType(), event.formKey(), event.processDefinitionKey());
    }
}