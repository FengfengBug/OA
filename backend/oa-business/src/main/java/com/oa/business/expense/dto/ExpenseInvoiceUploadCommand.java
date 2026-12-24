package com.oa.business.expense.dto;

/**
 * 上传发票命令（Task5.3）。
 *
 * @param originalName 原始文件名（含扩展名）
 * @param contentType  客户端声明的内容类型（仅作参考，服务端按文件魔数重新识别）
 * @param size         文件字节数
 * @param content      文件字节内容
 */
public record ExpenseInvoiceUploadCommand(
        String originalName,
        String contentType,
        long size,
        byte[] content) {
}