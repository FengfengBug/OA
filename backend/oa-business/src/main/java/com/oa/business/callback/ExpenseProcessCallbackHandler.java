package com.oa.business.callback;

import com.oa.business.expense.config.ExpenseProperties;
import com.oa.business.expense.mapper.ExpenseApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.springframework.stereotype.Component;

/**
 * 报销审批回调处理器（Task5.5）：流程终态自动更新 {@code biz_expense_apply.status}
 * （COMPLETED → APPROVED、REJECTED → REJECTED、WITHDRAWN → WITHDRAWN），打款状态保持 UNPAID。
 * 找不到报销单或已非 RUNNING 时幂等忽略。
 */
@Component
public class ExpenseProcessCallbackHandler extends AbstractBusinessProcessCallbackHandler {

    private final ExpenseApplicationMapper applicationMapper;

    public ExpenseProcessCallbackHandler(
            ExpenseApplicationMapper applicationMapper,
            ExpenseProperties properties) {
        super(properties.businessType(), properties.formKey(), properties.processDefinitionKey());
        this.applicationMapper = applicationMapper;
    }

    @Override
    public void handle(WorkflowProcessEndedEvent event) {
        String targetStatus = ProcessCallbackSupport.resolveTargetStatus(event.finalStatus());
        if (!ProcessCallbackSupport.isSupportedTargetStatus(targetStatus)) {
            return;
        }
        applicationMapper.finishRunning(
                event.businessKey(),
                event.processInstanceId(),
                targetStatus,
                ProcessCallbackSupport.resolveOperator(event.operatorId(), null),
                ProcessCallbackSupport.resolveNow(event.occurredAt()));
    }
}