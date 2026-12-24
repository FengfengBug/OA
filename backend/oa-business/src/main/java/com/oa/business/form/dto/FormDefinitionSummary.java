package com.oa.business.form.dto;

import java.time.Instant;

/**
 * 动态表单定义列表摘要（不含完整 schema，避免列表响应过大）。
 *
 * @param id          表单定义 ID
 * @param formKey     表单标识
 * @param formName    表单名称
 * @param description 表单说明（可为 null）
 * @param version     版本号
 * @param status      状态：DRAFT/PUBLISHED/ARCHIVED
 * @param fieldCount  字段数量
 * @param publishedAt 发布时间（未发布过为 null）
 * @param createdBy   创建人用户 ID
 * @param createdAt   创建时间（UTC）
 * @param updatedAt   更新时间（UTC）
 */
public record FormDefinitionSummary(
        Long id,
        String formKey,
        String formName,
        String description,
        int version,
        String status,
        int fieldCount,
        Instant publishedAt,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {
}