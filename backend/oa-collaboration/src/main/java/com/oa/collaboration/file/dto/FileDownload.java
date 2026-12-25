package com.oa.collaboration.file.dto;

/**
 * 文件下载结果。
 *
 * @param originalName 原始文件名
 * @param contentType  MIME 类型
 * @param extension    小写扩展名
 * @param content      文件字节内容
 */
public record FileDownload(String originalName, String contentType, String extension, byte[] content) {
}