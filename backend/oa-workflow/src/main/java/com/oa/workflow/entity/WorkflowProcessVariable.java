package com.oa.workflow.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 工作流流程变量快照实体，对应表 {@code wf_process_variable}。
 *
 * <p>启动流程时把全部流程变量（标准变量 + 业务变量）按名/值/类型逐行持久化，
 * 数值以十进制规范文本保存，读取时按类型还原为 Long/BigDecimal/Boolean/String。</p>
 */
@TableName("wf_process_variable")
public class WorkflowProcessVariable {

    public static final String TYPE_STRING = "STRING";
    public static final String TYPE_BOOLEAN = "BOOLEAN";
    public static final String TYPE_NUMBER = "NUMBER";
    public static final String TYPE_LIST = "LIST";

    @TableId(type = IdType.AUTO)
    private Long id;

    private String processInstanceId;

    private String businessKey;

    private String variableKey;

    private String variableType;

    private String valueText;

    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getProcessInstanceId() {
        return processInstanceId;
    }

    public void setProcessInstanceId(String processInstanceId) {
        this.processInstanceId = processInstanceId;
    }

    public String getBusinessKey() {
        return businessKey;
    }

    public void setBusinessKey(String businessKey) {
        this.businessKey = businessKey;
    }

    public String getVariableKey() {
        return variableKey;
    }

    public void setVariableKey(String variableKey) {
        this.variableKey = variableKey;
    }

    public String getVariableType() {
        return variableType;
    }

    public void setVariableType(String variableType) {
        this.variableType = variableType;
    }

    public String getValueText() {
        return valueText;
    }

    public void setValueText(String valueText) {
        this.valueText = valueText;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}