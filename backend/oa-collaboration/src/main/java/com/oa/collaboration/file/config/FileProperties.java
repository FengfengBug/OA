package com.oa.collaboration.file.config;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 文件中心配置，绑定 {@code oa.file.*}（Task7.4）。
 *
 * @param maxSizeMb         单文件大小上限（MB），默认 20，允许 1~100
 * @param allowedExtensions 允许上传的扩展名白名单（大小写不敏感，不含点）
 */
@ConfigurationProperties(prefix = "oa.file")
public record FileProperties(Integer maxSizeMb, List<String> allowedExtensions) {

    public static final int DEFAULT_MAX_SIZE_MB = 20;
    public static final List<String> DEFAULT_ALLOWED_EXTENSIONS = List.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv",
            "png", "jpg", "jpeg", "webp", "gif", "zip");

    public FileProperties {
        maxSizeMb = maxSizeMb == null ? DEFAULT_MAX_SIZE_MB : maxSizeMb;
        if (maxSizeMb < 1 || maxSizeMb > 100) {
            throw new IllegalArgumentException("oa.file.max-size-mb 必须在 1~100 之间");
        }
        List<String> source = allowedExtensions == null || allowedExtensions.isEmpty()
                ? DEFAULT_ALLOWED_EXTENSIONS
                : allowedExtensions;
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : source) {
            if (item == null) {
                continue;
            }
            String value = item.trim().toLowerCase(Locale.ROOT);
            if (value.startsWith(".")) {
                value = value.substring(1);
            }
            if (!value.isEmpty()) {
                if (value.length() > 16 || !value.matches("[a-z0-9]+")) {
                    throw new IllegalArgumentException("oa.file.allowed-extensions 含非法扩展名: " + item);
                }
                normalized.add(value);
            }
        }
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("oa.file.allowed-extensions 不能为空");
        }
        allowedExtensions = List.copyOf(normalized);
    }

    public static FileProperties defaults() {
        return new FileProperties(DEFAULT_MAX_SIZE_MB, DEFAULT_ALLOWED_EXTENSIONS);
    }

    public long maxSizeBytes() {
        return maxSizeMb * 1024L * 1024L;
    }

    public boolean isAllowedExtension(String extension) {
        return extension != null && allowedExtensions.contains(extension.toLowerCase(Locale.ROOT));
    }
}