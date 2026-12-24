package com.oa.business.callback;

import com.oa.business.procurement.config.SealProperties;
import com.oa.business.procurement.seal.mapper.SealApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.springframework.stereotype.Component;

/**
 * 用印审批回调处理器（Task5.5）：流程终态自动更新 {@code biz_seal_apply.status}
 * （COMPLETED → APPROVED、REJECTED → REJECTED、WITHDRAWN → WITHDRAWN）；审批通过时写入归档时间
 * {@code archived_at}（归档编号在提交时已预留），驳回/撤回保持归档时间为空。
 * 找不到用印申请或已非 RUNNING 时幂等忽略。
 */
@Component
public class SealProcessCallbackHandler extends AbstractBusinessProcessCallbackHandler {

    private final SealApplicationMapper applicationMapper;

    public SealProcessCallbackHandler(
            SealApplicationMapper applicationMapper,
            SealProperties properties) {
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