package com.oa.business.dashboard.mapper;

/**
 * 按流程定义分组的审批指标 SQL 聚合行。
 */
public class ApprovalProcessRow extends ApprovalSummaryRow {

    private String processDefinitionKey;

    public String processDefinitionKey() {
        return processDefinitionKey;
    }

    public void setProcessDefinitionKey(String processDefinitionKey) {
        this.processDefinitionKey = processDefinitionKey;
    }
}