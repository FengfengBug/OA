package com.oa.boot.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MinIO 对象存储配置，绑定 {@code oa.storage.minio.*}。
 *
 * <p>允许在未配置访问凭据时启动应用（仅在实际访问对象存储时返回明确业务错误），
 * 以便本地单元测试与不依赖 MinIO 的问题排查。</p>
 *
 * @param endpoint   MinIO S3 API 地址（如 http://127.0.0.1:9000）
 * @param accessKey  访问密钥（对应 MINIO_ROOT_USER / 服务账号 Access Key）
 * @param secretKey  访问密钥密码（对应 MINIO_ROOT_PASSWORD / 服务账号 Secret Key）
 * @param bucket     默认桶名
 */
@ConfigurationProperties(prefix = "oa.storage.minio")
public record MinioProperties(
        String endpoint,
        String accessKey,
        String secretKey,
        String bucket) {

    public static final String DEFAULT_ENDPOINT = "http://127.0.0.1:9000";
    public static final String DEFAULT_BUCKET = "oa-files";

    public MinioProperties {
        endpoint = endpoint == null || endpoint.isBlank() ? DEFAULT_ENDPOINT : endpoint.trim();
        accessKey = accessKey == null ? "" : accessKey.trim();
        secretKey = secretKey == null ? "" : secretKey.trim();
        bucket = bucket == null || bucket.isBlank() ? DEFAULT_BUCKET : bucket.trim();
        if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) {
            throw new IllegalArgumentException("oa.storage.minio.endpoint 必须以 http:// 或 https:// 开头");
        }
        if (!bucket.matches("^[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]$")) {
            throw new IllegalArgumentException(
                    "oa.storage.minio.bucket 必须为 3~63 位小写字母、数字、点或短横线，且首尾为字母或数字");
        }
    }

    /**
     * 是否已配置访问凭据。
     */
    public boolean configured() {
        return !accessKey.isEmpty() && !secretKey.isEmpty();
    }
}