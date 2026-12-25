package com.oa.collaboration.file.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.file.config.FileConfiguration;
import com.oa.collaboration.file.config.FileProperties;
import com.oa.collaboration.file.dto.FileDownload;
import com.oa.collaboration.file.dto.FileScope;
import com.oa.collaboration.file.dto.FileUploadCommand;
import com.oa.collaboration.file.dto.FileUserProfile;
import com.oa.collaboration.file.dto.FileView;
import com.oa.collaboration.file.entity.SysFile;
import com.oa.collaboration.file.mapper.SysFileMapper;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 文件中心服务（Task7.4）。
 *
 * <p>元数据写入 {@code sys_file}，内容写入 MinIO（对象键 {@code file-center/{yyyy}/{MM}/{uuid}.{ext}} 由服务端生成）。
 * 列表、下载、删除均按数据范围过滤；不可见与不存在统一返回 404，避免泄露文件是否存在；
 * 删除仅上传人本人或具备 {@code collaboration:file:manage} 权限可执行。</p>
 */
@Service
public class FileCenterService {

    public static final String CATEGORY_GENERAL = "GENERAL";
    public static final String CATEGORY_CONTRACT = "CONTRACT";
    public static final String CATEGORY_INVOICE = "INVOICE";
    public static final String CATEGORY_ATTENDANCE = "ATTENDANCE";
    public static final String CATEGORY_OTHER = "OTHER";
    public static final List<String> CATEGORIES = List.of(
            CATEGORY_GENERAL, CATEGORY_CONTRACT, CATEGORY_INVOICE, CATEGORY_ATTENDANCE, CATEGORY_OTHER);

    private static final Logger log = LoggerFactory.getLogger(FileCenterService.class);
    private static final int MAX_NAME_LENGTH = 200;
    private static final int MAX_REMARK_LENGTH = 200;
    private static final int MAX_KEYWORD_LENGTH = 64;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Map<String, String> EXTENSION_CONTENT_TYPES = Map.ofEntries(
            Map.entry("pdf", "application/pdf"),
            Map.entry("doc", "application/msword"),
            Map.entry("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
            Map.entry("xls", "application/vnd.ms-excel"),
            Map.entry("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            Map.entry("ppt", "application/vnd.ms-powerpoint"),
            Map.entry("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
            Map.entry("txt", "text/plain"),
            Map.entry("md", "text/markdown"),
            Map.entry("csv", "text/csv"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("gif", "image/gif"),
            Map.entry("zip", "application/zip"));

    private final SysFileMapper fileMapper;
    private final FileObjectStorage objectStorage;
    private final FileProperties properties;
    private final Clock clock;

    public FileCenterService(SysFileMapper fileMapper,
            FileObjectStorage objectStorage,
            FileProperties properties,
            @Qualifier(FileConfiguration.CLOCK_BEAN) Clock clock) {
        this.fileMapper = fileMapper;
        this.objectStorage = objectStorage;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * 分页查询当前数据范围内可见的文件。
     */
    public PageResult<FileView> pageFiles(int page, int size, String keyword, String category, FileScope scope) {
        if (page < 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "页码必须大于等于 1");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "每页条数必须在 1~" + MAX_PAGE_SIZE + " 之间");
        }
        String normalizedKeyword = keyword == null || keyword.isBlank() ? null : keyword.trim();
        if (normalizedKeyword != null && normalizedKeyword.length() > MAX_KEYWORD_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "查询关键字长度不能超过 " + MAX_KEYWORD_LENGTH + " 个字符");
        }
        String normalizedCategory = normalizeCategory(category, null);
        FileScope effectiveScope = scope == null ? FileScope.none() : scope;
        if (!effectiveScope.hasVisibleData()) {
            return PageResult.of(0, page, size, List.of());
        }
        Page<SysFile> result = fileMapper.selectFilePage(
                new Page<>(page, size),
                effectiveScope.scope().name(),
                effectiveScope.userId(),
                effectiveScope.deptIds(),
                normalizedKeyword,
                normalizedCategory);
        List<FileView> views = result.getRecords().stream().map(this::toView).toList();
        return PageResult.of(result.getTotal(), page, size, views);
    }

    /**
     * 上传文件：校验、写入对象存储，再保存元数据；元数据保存失败时尽力清理已上传对象。
     */
    @Transactional
    public FileView uploadFile(FileUploadCommand command, Long operatorId) {
        if (operatorId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        if (command == null || command.content() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择要上传的文件");
        }
        FileUserProfile profile = fileMapper.selectActiveUserProfile(operatorId);
        if (profile == null || profile.getDeptId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前账号或所属部门状态异常，无法上传文件");
        }
        byte[] content = command.content();
        if (content.length == 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件内容不能为空");
        }
        if (content.length > properties.maxSizeBytes()) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "文件大小不能超过 " + properties.maxSizeMb() + " MB");
        }
        String originalName = sanitizeFileName(command.originalName());
        String extension = extensionOf(originalName);
        if (!properties.isAllowedExtension(extension)) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "不支持的文件类型，仅允许上传：" + String.join("、", properties.allowedExtensions()) + " 文件");
        }
        String category = normalizeCategory(command.category(), CATEGORY_GENERAL);
        String remark = normalizeRemark(command.remark());
        String contentType = resolveContentType(extension);

        LocalDateTime now = LocalDateTime.now(clock);
        String objectKey = "file-center/%04d/%02d/%s.%s".formatted(
                now.getYear(), now.getMonthValue(), UUID.randomUUID().toString().replace("-", ""), extension);
        objectStorage.store(objectKey, content, contentType);

        SysFile entity = new SysFile();
        entity.setOriginalName(originalName);
        entity.setExtension(extension);
        entity.setContentType(contentType);
        entity.setSizeBytes((long) content.length);
        entity.setSha256(sha256Hex(content));
        entity.setCategory(category);
        entity.setObjectKey(objectKey);
        entity.setUploaderId(operatorId);
        entity.setUploaderName(limit(profile.displayName(), 64));
        entity.setDeptId(profile.getDeptId());
        entity.setDeptName(profile.getDeptName() == null ? null : limit(profile.getDeptName(), 100));
        entity.setRemark(remark);
        entity.setDeleted(0);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            fileMapper.insert(entity);
        } catch (RuntimeException ex) {
            log.error("保存文件元数据失败，尝试清理对象 {}", objectKey, ex);
            try {
                objectStorage.delete(objectKey);
            } catch (RuntimeException cleanupEx) {
                log.warn("清理已上传对象 {} 失败", objectKey, cleanupEx);
            }
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "保存文件元数据失败，请稍后重试");
        }
        return toView(entity);
    }

    /**
     * 下载当前数据范围内可见的文件。
     */
    public FileDownload downloadFile(Long id, FileScope scope) {
        validateId(id);
        SysFile file = requireVisible(id, scope);
        byte[] content = objectStorage.fetch(file.getObjectKey());
        return new FileDownload(file.getOriginalName(), file.getContentType(), file.getExtension(), content);
    }

    /**
     * 删除文件：仅上传人本人或具备 manage 权限可删除；先软删元数据，再尽力删除对象存储内容。
     */
    @Transactional
    public void deleteFile(Long id, Long operatorId, FileScope scope, boolean canManage) {
        validateId(id);
        if (operatorId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        SysFile file = requireVisible(id, scope);
        if (!canManage && !operatorId.equals(file.getUploaderId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权删除该文件");
        }
        int affected = fileMapper.softDelete(id, LocalDateTime.now(clock));
        if (affected == 0) {
            throw new BusinessException(ResultCode.NOT_FOUND, "文件不存在");
        }
        try {
            objectStorage.delete(file.getObjectKey());
        } catch (RuntimeException ex) {
            log.warn("删除对象 {} 失败（元数据已软删除，待后续清理）", file.getObjectKey(), ex);
        }
    }

    private SysFile requireVisible(Long id, FileScope scope) {
        FileScope effectiveScope = scope == null ? FileScope.none() : scope;
        if (!effectiveScope.hasVisibleData()) {
            throw new BusinessException(ResultCode.NOT_FOUND, "文件不存在");
        }
        SysFile file = fileMapper.selectVisibleById(
                id, effectiveScope.scope().name(), effectiveScope.userId(), effectiveScope.deptIds());
        if (file == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "文件不存在");
        }
        return file;
    }

    private void validateId(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件 ID 必须大于 0");
        }
    }

    private String sanitizeFileName(String raw) {
        if (raw == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件名不能为空");
        }
        String normalized = raw.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        if (slash >= 0) {
            normalized = normalized.substring(slash + 1);
        }
        StringBuilder cleaned = new StringBuilder(normalized.length());
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (ch >= 32 && ch != 127) {
                cleaned.append(ch);
            }
        }
        String name = cleaned.toString().trim();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件名不能为空");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件名长度不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return name;
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) {
            return "";
        }
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String normalizeCategory(String raw, String defaultCategory) {
        if (raw == null || raw.isBlank()) {
            return defaultCategory;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (!CATEGORIES.contains(value)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "文件分类无效，可选值：" + String.join("、", CATEGORIES));
        }
        return value;
    }

    private String normalizeRemark(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_REMARK_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "备注长度不能超过 " + MAX_REMARK_LENGTH + " 个字符");
        }
        return value;
    }

    private String resolveContentType(String extension) {
        return EXTENSION_CONTENT_TYPES.getOrDefault(extension, "application/octet-stream");
    }

    private String sha256Hex(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", ex);
        }
    }

    private String limit(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private FileView toView(SysFile file) {
        return new FileView(
                file.getId(),
                file.getOriginalName(),
                file.getExtension(),
                file.getContentType(),
                file.getSizeBytes() == null ? 0L : file.getSizeBytes(),
                file.getCategory(),
                file.getUploaderId(),
                file.getUploaderName(),
                file.getDeptId(),
                file.getDeptName(),
                file.getRemark(),
                file.getCreatedAt());
    }
}