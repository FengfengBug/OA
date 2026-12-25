package com.oa.collaboration.file.dto;

import java.time.LocalDateTime;

/**
 * 文件元数据视图（不暴露 MinIO 对象键）。
 */
public record FileView(
        Long id,
        String originalName,
        String extension,
        String contentType,
        long sizeBytes,
        String category,
        Long uploaderId,
        String uploaderName,
        Long deptId,
        String deptName,
        String remark,
        LocalDateTime createdAt) {
}