package com.oa.business.form.dto;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

/**
 * 动态表单定义详情（含完整 schema JSON）。
 *
 * @param id          表单定义 ID
 * @param formKey     表单标识
 * @param formName    表单名称
 * @param description 表单说明（可为 null）
 * @param version     版本号
 * @param status      状态：DRAFT/PUBLISHED/ARCHIVED
 * @param schema      规范化后的表单定义 JSON（schemaVersion=1）
 * @param fieldCount  字段数量
 * @param publishedAt 发布时间（未发布过为 null）
 * @param createdBy   创建人用户 ID
 * @param updatedBy   最后更新人用户 ID（可为 null）
 * @param createdAt   创建时间（UTC）
 * @param updatedAt   更新时间（UTC）
 */
public record FormDefinitionDetail(
        Long id,
        String formKey,
        String formName,
        String description,
        int version,
        String status,
        JsonNode schema,
        int fieldCount,
        Instant publishedAt,
        Long createdBy,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt) {
}