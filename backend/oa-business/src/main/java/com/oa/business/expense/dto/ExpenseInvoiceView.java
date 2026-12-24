package com.oa.business.expense.dto;

import java.time.Instant;

/**
 * 报销发票元数据展示项（Task5.3）。
 *
 * <p>不暴露 MinIO 对象键，下载统一经受权限与数据权限保护的下载接口。</p>
 */
public record ExpenseInvoiceView(
        Long id,
        Long applyId,
        String originalName,
        String contentType,
        long sizeBytes,
        String sha256,
        Instant createdAt) {
}