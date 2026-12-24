package com.oa.business.callback;

import com.oa.workflow.event.WorkflowProcessEndedEvent;

/**
 * 业务审批回调处理器基类：统一终态判断与业务类型/表单标识/流程定义 key 匹配规则。
 */
abstract class AbstractBusinessProcessCallbackHandler implements BusinessProcessCallbackHandler {

    private final String expectedBusinessType;
    private final String expectedFormKey;
    private final String expectedProcessDefinitionKey;

    protected AbstractBusinessProcessCallbackHandler(
            String expectedBusinessType,
            String expectedFormKey,
            String expectedProcessDefinitionKey) {
        this.expectedBusinessType = expectedBusinessType;
        this.expectedFormKey = expectedFormKey;
        this.expectedProcessDefinitionKey = expectedProcessDefinitionKey;
    }

    @Override
    public boolean supports(WorkflowProcessEndedEvent event) {
        if (event == null
                || event.businessKey() == null || event.businessKey().isBlank()
                || event.processInstanceId() == null || event.processInstanceId().isBlank()) {
            return false;
        }
        String targetStatus = ProcessCallbackSupport.resolveTargetStatus(event.finalStatus());
        if (!ProcessCallbackSupport.isSupportedTargetStatus(targetStatus)) {
            return false;
        }
        return ProcessCallbackSupport.matches(event.businessType(), expectedBusinessType)
                || ProcessCallbackSupport.matches(event.formKey(), expectedFormKey)
                || ProcessCallbackSupport.matches(event.processDefinitionKey(), expectedProcessDefinitionKey);
    }
}