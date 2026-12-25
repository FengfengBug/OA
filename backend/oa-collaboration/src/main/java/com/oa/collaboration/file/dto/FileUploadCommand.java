package com.oa.collaboration.file.dto;

/**
 * 上传文件命令（由控制层从 multipart 请求组装）。
 *
 * @param originalName 客户端原始文件名
 * @param content      文件字节内容
 * @param category     文件分类（可空，默认 GENERAL）
 * @param remark       备注（可空）
 */
public record FileUploadCommand(String originalName, byte[] content, String category, String remark) {
}