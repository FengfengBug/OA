package com.oa.boot.desktop.storage;

import java.nio.file.Path;

import com.oa.business.expense.spi.ExpenseInvoiceStorage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 桌面模式报销发票存储：使用本机目录替代 MinIO，接口契约与 MinIO 实现一致。
 */
@Component
@Profile("desktop")
public class LocalExpenseInvoiceStorage implements ExpenseInvoiceStorage {

    private static final String UNAVAILABLE_MESSAGE = "发票存储服务暂不可用，请稍后重试";

    private final Path root;

    public LocalExpenseInvoiceStorage(@Value("${oa.desktop.storage-dir:}") String storageDir) {
        this.root = DesktopStorageSupport.root(storageDir);
    }

    @Override
    public void store(String objectKey, byte[] content, String contentType) {
        DesktopStorageSupport.store(root, objectKey, content, UNAVAILABLE_MESSAGE);
    }

    @Override
    public byte[] fetch(String objectKey) {
        return DesktopStorageSupport.fetch(root, objectKey, "发票文件不存在", UNAVAILABLE_MESSAGE);
    }

    @Override
    public void delete(String objectKey) {
        DesktopStorageSupport.delete(root, objectKey, UNAVAILABLE_MESSAGE);
    }
}