package com.oa.boot.desktop.storage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.core.io.ClassPathResource;

/**
 * 桌面单 JAR 模式的本地文件存储辅助方法。
 *
 * <p>上传内容写入本机 {@code oa.desktop.storage-dir} 目录；读取时优先读取本地文件，
 * 找不到时回退到 JAR 内置的 {@code classpath:/desktop/storage/} 演示附件，
 * 保证首次导入演示数据后文件中心示例文件仍可下载。</p>
 */
final class DesktopStorageSupport {

    private DesktopStorageSupport() {
    }

    static Path root(String storageDir) {
        String configured = storageDir == null ? "" : storageDir.trim();
        if (configured.isEmpty()) {
            return Paths.get(System.getProperty("user.home"), ".oa-desktop", "storage").toAbsolutePath().normalize();
        }
        return Paths.get(configured).toAbsolutePath().normalize();
    }

    static void store(Path root, String objectKey, byte[] content, String failureMessage) {
        Path target = resolve(root, objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, failureMessage, ex);
        }
    }

    static byte[] fetch(Path root, String objectKey, String notFoundMessage, String failureMessage) {
        Path target = resolve(root, objectKey);
        try {
            if (Files.isRegularFile(target)) {
                return Files.readAllBytes(target);
            }
            String normalizedKey = normalizeKey(objectKey);
            ClassPathResource bundled = new ClassPathResource("desktop/storage/" + normalizedKey);
            if (bundled.exists()) {
                try (InputStream input = bundled.getInputStream()) {
                    return input.readAllBytes();
                }
            }
            throw new BusinessException(ResultCode.NOT_FOUND, notFoundMessage);
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, failureMessage, ex);
        }
    }

    static void delete(Path root, String objectKey, String failureMessage) {
        Path target = resolve(root, objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException(ResultCode.INTERNAL_ERROR, failureMessage, ex);
        }
    }

    private static Path resolve(Path root, String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "对象键不能为空");
        }
        Path target = root.resolve(normalizeKey(objectKey)).normalize();
        if (!target.startsWith(root)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "对象键不合法");
        }
        return target;
    }

    private static String normalizeKey(String objectKey) {
        return objectKey.replace('\\', '/');
    }
}