package com.oa.collaboration.file.service;

/**
 * 文件中心对象存储 SPI（由 {@code oa-boot} 提供 MinIO 实现）。
 */
public interface FileObjectStorage {

    /**
     * 上传对象。
     *
     * @param objectKey   对象键（服务端生成）
     * @param content     文件字节
     * @param contentType MIME 类型
     */
    void store(String objectKey, byte[] content, String contentType);

    /**
     * 下载对象字节。
     *
     * @param objectKey 对象键
     * @return 文件字节；对象不存在时抛出 404 业务异常
     */
    byte[] fetch(String objectKey);

    /**
     * 删除对象（幂等，对象不存在视为成功）。
     *
     * @param objectKey 对象键
     */
    void delete(String objectKey);
}