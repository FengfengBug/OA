package com.oa.boot.file;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import com.oa.boot.storage.MinioProperties;
import com.oa.collaboration.file.service.FileObjectStorage;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.errors.ErrorResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 文件中心的 MinIO 对象存储实现（Task7.4），复用 {@code oa.storage.minio.*} 配置与 {@code oa-files} 桶。
 *
 * <p>客户端按需惰性创建；首次操作时确保桶存在（不存在则创建）。未配置凭据或网络失败时统一返回 50000 业务错误，
 * 避免泄露对象存储内部细节。对象键由业务层生成，本类不负责权限判断。</p>
 */
@Component
@Profile("!desktop")
public class MinioFileObjectStorage implements FileObjectStorage, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(MinioFileObjectStorage.class);
    private static final String STORAGE_UNAVAILABLE_MESSAGE = "文件存储服务暂不可用，请稍后重试";

    private final MinioProperties properties;
    private volatile MinioClient client;
    private volatile boolean bucketReady;

    public MinioFileObjectStorage(MinioProperties properties) {
        this.properties = properties;
    }

    @Override
    public void store(String objectKey, byte[] content, String contentType) {
        try {
            MinioClient minio = client();
            ensureBucket(minio);
            minio.putObject(PutObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .stream(new ByteArrayInputStream(content), (long) content.length, -1L)
                    .contentType(contentType)
                    .build());
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("文件上传 MinIO 失败: bucket={}, objectKey={}", properties.bucket(), objectKey, ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, STORAGE_UNAVAILABLE_MESSAGE);
        }
    }

    @Override
    public byte[] fetch(String objectKey) {
        try {
            MinioClient minio = client();
            ensureBucket(minio);
            try (GetObjectResponse response = minio.getObject(GetObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .build())) {
                return readAllBytes(response);
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equals(ex.errorResponse().code())) {
                throw new BusinessException(ResultCode.NOT_FOUND, "文件内容不存在");
            }
            log.warn("文件读取 MinIO 失败: bucket={}, objectKey={}", properties.bucket(), objectKey, ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, STORAGE_UNAVAILABLE_MESSAGE);
        } catch (Exception ex) {
            log.warn("文件读取 MinIO 失败: bucket={}, objectKey={}", properties.bucket(), objectKey, ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, STORAGE_UNAVAILABLE_MESSAGE);
        }
    }

    @Override
    public void delete(String objectKey) {
        try {
            MinioClient minio = client();
            ensureBucket(minio);
            minio.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.bucket())
                    .object(objectKey)
                    .build());
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("文件删除 MinIO 对象失败: bucket={}, objectKey={}", properties.bucket(), objectKey, ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, STORAGE_UNAVAILABLE_MESSAGE);
        }
    }

    @Override
    public void close() {
        MinioClient current = client;
        if (current != null) {
            try {
                current.close();
            } catch (Exception ex) {
                log.debug("关闭 MinIO 客户端时出现异常: {}", ex.getMessage());
            }
        }
    }

    private MinioClient client() {
        MinioClient current = client;
        if (current == null) {
            synchronized (this) {
                current = client;
                if (current == null) {
                    if (!properties.configured()) {
                        throw new BusinessException(
                                ResultCode.INTERNAL_ERROR, "对象存储未配置访问凭据，请联系管理员");
                    }
                    current = MinioClient.builder()
                            .endpoint(properties.endpoint())
                            .credentials(properties.accessKey(), properties.secretKey())
                            .build();
                    client = current;
                }
            }
        }
        return current;
    }

    private void ensureBucket(MinioClient minio) throws Exception {
        if (bucketReady) {
            return;
        }
        synchronized (this) {
            if (bucketReady) {
                return;
            }
            boolean exists = minio.bucketExists(BucketExistsArgs.builder()
                    .bucket(properties.bucket())
                    .build());
            if (!exists) {
                minio.makeBucket(MakeBucketArgs.builder()
                        .bucket(properties.bucket())
                        .build());
            }
            bucketReady = true;
        }
    }

    private static byte[] readAllBytes(InputStream inputStream) throws Exception {
        try (InputStream stream = inputStream) {
            return stream.readAllBytes();
        }
    }
}