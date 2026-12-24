package com.oa.workflow.dto;

import java.time.Instant;

/**
 * 流程定义视图对象。
 *
 * @param id              流程定义 ID（与具体版本绑定）
 * @param key             流程定义 key（BPMN process id）
 * @param name            流程定义名称（BPMN 未填写名称时回退为 key）
 * @param version         版本号（同一 key 每次成功部署自动递增）
 * @param deploymentId    所属部署 ID
 * @param deploymentName  所属部署名称
 * @param resourceName    BPMN 资源文件名
 * @param description     流程定义描述
 * @param suspended       是否已挂起（true 表示挂起，false 表示启用）
 * @param deploymentTime  部署时间（UTC）
 */
public record ProcessDefinitionItem(
        String id,
        String key,
        String name,
        int version,
        String deploymentId,
        String deploymentName,
        String resourceName,
        String description,
        boolean suspended,
        Instant deploymentTime) {
}