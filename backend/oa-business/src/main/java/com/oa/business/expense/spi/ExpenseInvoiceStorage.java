package com.oa.business.expense.spi;

/**
 * 发票文件存储端口（Task5.3）。
 *
 * <p>业务模块只依赖该端口，由启动模块提供 MinIO 实现；单元测试可替换为内存实现。
 * 实现需保证同一 {@code objectKey} 覆盖写具备幂等性，删除不存在对象不报错。</p>
 */
public interface ExpenseInvoiceStorage {

    /**
     * 上传（覆盖）对象。
     *
     * @param objectKey   MinIO 对象键
     * @param content     文件字节
     * @param contentType 服务端识别的内容类型
     */
    void store(String objectKey, byte[] content, String contentType);

    /**
     * 读取对象全部字节。
     *
     * @param objectKey MinIO 对象键
     * @return 文件字节
     */
    byte[] fetch(String objectKey);

    /**
     * 删除对象；对象不存在时应视为成功。
     *
     * @param objectKey MinIO 对象键
     */
    void delete(String objectKey);
}