package com.oa.business.expense.dto;

/**
 * 发票下载结果（Task5.3）。
 *
 * @param originalName 原始文件名
 * @param contentType  服务端识别的内容类型
 * @param content      文件字节
 */
public record ExpenseInvoiceDownload(
        String originalName,
        String contentType,
        byte[] content) {
}