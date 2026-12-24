package com.oa.business.callback;

import com.oa.business.procurement.config.PurchaseProperties;
import com.oa.business.procurement.purchase.mapper.PurchaseApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.springframework.stereotype.Component;

/**
 * 采购审批回调处理器（Task5.5）：流程终态自动更新 {@code biz_purchase_apply.status}
 * （COMPLETED → APPROVED、REJECTED → REJECTED、WITHDRAWN → WITHDRAWN）；审批通过时写入归档时间
 * {@code archived_at}（归档编号在提交时已预留），驳回/撤回保持归档时间为空。
 * 找不到采购申请或已非 RUNNING 时幂等忽略。
 */
@Component
public class PurchaseProcessCallbackHandler extends AbstractBusinessProcessCallbackHandler {

    private final PurchaseApplicationMapper applicationMapper;

    public PurchaseProcessCallbackHandler(
            PurchaseApplicationMapper applicationMapper,
            PurchaseProperties properties) {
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