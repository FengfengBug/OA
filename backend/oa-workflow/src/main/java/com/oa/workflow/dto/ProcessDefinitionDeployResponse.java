package com.oa.workflow.dto;

import java.time.Instant;
import java.util.List;

/**
 * 流程定义部署结果。
 *
 * @param deploymentId    部署 ID
 * @param deploymentName  部署名称
 * @param deploymentTime  部署时间（UTC）
 * @param definitions     本次部署生成的流程定义（通常为 1 条，支持一个 BPMN 文件包含多个流程）
 */
public record ProcessDefinitionDeployResponse(
        String deploymentId,
        String deploymentName,
        Instant deploymentTime,
        List<ProcessDefinitionItem> definitions) {

    public ProcessDefinitionDeployResponse {
        definitions = definitions == null ? List.of() : List.copyOf(definitions);
    }
}