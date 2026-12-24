package com.oa.business.expense.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

import com.oa.business.expense.config.ExpenseProperties;
import com.oa.business.expense.dto.ExpenseInvoiceDownload;
import com.oa.business.expense.dto.ExpenseInvoiceUploadCommand;
import com.oa.business.expense.dto.ExpenseInvoiceView;
import com.oa.business.expense.entity.ExpenseApplication;
import com.oa.business.expense.entity.ExpenseInvoice;
import com.oa.business.expense.mapper.ExpenseApplicationMapper;
import com.oa.business.expense.mapper.ExpenseInvoiceMapper;
import com.oa.business.expense.spi.ExpenseInvoiceStorage;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报销发票服务（Task5.3）：MinIO 上传/下载/删除与元数据落库。
 *
 * <p>安全约束：仅接受真实的 PDF/JPG/PNG（按文件魔数识别，扩展名必须匹配）；服务端重新识别
 * content-type，不信任客户端声明；文件名去除路径并限制长度；对象键随机生成且全局唯一；
 * 未绑定发票仅上传人可下载/删除，已绑定发票按报销申请的数据权限校验可见性。</p>
 */
@Service
public class ExpenseInvoiceService {

    private static final Logger log = LoggerFactory.getLogger(ExpenseInvoiceService.class);
    private static final DateTimeFormatter OBJECT_KEY_DATE = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final int MAX_FILENAME_LENGTH = 255;
    private static final String OBJECT_KEY_PREFIX = "expense-invoices/";

    private final ExpenseInvoiceMapper invoiceMapper;
    private final ExpenseApplicationMapper applicationMapper;
    private final ExpenseInvoiceStorage storage;
    private final ExpenseProperties properties;

    public ExpenseInvoiceService(
            ExpenseInvoiceMapper invoiceMapper,
            ExpenseApplicationMapper applicationMapper,
            ExpenseInvoiceStorage storage,
            ExpenseProperties properties) {
        this.invoiceMapper = invoiceMapper;
        this.applicationMapper = applicationMapper;
        this.storage = storage;
        this.properties = properties;
    }

    /**
     * 上传发票：校验文件、存入 MinIO 并写入发票元数据（{@code applyId=null} 待提交绑定）。
     * 若元数据落库失败会补偿删除已上传对象。
     */
    @Transactional(rollbackFor = Exception.class)
    public ExpenseInvoiceView upload(ExpenseInvoiceUploadCommand command, Long operatorId) {
        requireOperator(operatorId);
        if (command == null) {
            throw badRequest("发票上传参数不能为空");
        }
        byte[] content = command.content();
        if (content == null || content.length == 0) {
            throw badRequest("发票文件不能为空");
        }
        long size = content.length;
        if (size > properties.maxInvoiceSizeBytes()) {
            throw badRequest("发票文件大小不能超过 " + properties.maxInvoiceSizeMb() + "MB");
        }
        String originalName = sanitizeFilename(command.originalName());
        FileKind kind = resolveFileKind(originalName, content);
        int pending = invoiceMapper.countPendingByUploader(operatorId);
        if (pending >= properties.maxPendingInvoices()) {
            throw badRequest("待提交发票数量已达上限（" + properties.maxPendingInvoices()
                    + " 张），请先提交或删除");
        }

        LocalDateTime now = LocalDateTime.now();
        String objectKey = OBJECT_KEY_PREFIX + OBJECT_KEY_DATE.format(LocalDate.now()) + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + kind.storedExtension;
        String sha256 = sha256Hex(content);

        storage.store(objectKey, content, kind.contentType);

        ExpenseInvoice invoice = new ExpenseInvoice();
        invoice.setApplyId(null);
        invoice.setUploadedBy(operatorId);
        invoice.setOriginalName(originalName);
        invoice.setObjectKey(objectKey);
        invoice.setContentType(kind.contentType);
        invoice.setSizeBytes(size);
        invoice.setSha256(sha256);
        invoice.setCreatedAt(now);
        try {
            invoiceMapper.insert(invoice);
        } catch (RuntimeException ex) {
            try {
                storage.delete(objectKey);
            } catch (RuntimeException cleanupEx) {
                log.warn("发票元数据写入失败后清理 MinIO 对象失败: objectKey={}", objectKey, cleanupEx);
            }
            throw ex;
        }
        if (invoice.getId() == null) {
            throw new IllegalStateException("发票元数据写入后未返回主键");
        }
        return toView(invoice);
    }

    /**
     * 删除未绑定的发票：仅上传人本人且尚未关联报销申请时可删除，先删元数据再删 MinIO 对象。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long invoiceId, Long operatorId) {
        requireOperator(operatorId);
        if (invoiceId == null || invoiceId <= 0) {
            throw badRequest("发票 ID 必须大于 0");
        }
        ExpenseInvoice invoice = invoiceMapper.selectById(invoiceId);
        if (invoice == null || !operatorId.equals(invoice.getUploadedBy())) {
            throw new BusinessException(ResultCode.NOT_FOUND, "发票不存在: " + invoiceId);
        }
        if (invoice.getApplyId() != null) {
            throw new BusinessException(ResultCode.CONFLICT, "发票已关联报销申请，不能删除");
        }
        int deleted = invoiceMapper.deleteUnbound(invoiceId, operatorId);
        if (deleted == 0) {
            ExpenseInvoice latest = invoiceMapper.selectById(invoiceId);
            if (latest == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "发票不存在: " + invoiceId);
            }
            throw new BusinessException(ResultCode.CONFLICT, "发票已关联报销申请，不能删除");
        }
        storage.delete(invoice.getObjectKey());
    }

    /**
     * 下载发票：未绑定发票仅上传人可下载；已绑定发票须当前用户对所属报销申请具备数据权限。
     * 访问受限时统一返回 404，避免泄露发票是否存在。
     */
    @Transactional(readOnly = true)
    public ExpenseInvoiceDownload download(Long invoiceId, Long operatorId) {
        requireOperator(operatorId);
        if (invoiceId == null || invoiceId <= 0) {
            throw badRequest("发票 ID 必须大于 0");
        }
        ExpenseInvoice invoice = invoiceMapper.selectById(invoiceId);
        if (invoice == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "发票不存在: " + invoiceId);
        }
        if (invoice.getApplyId() == null) {
            if (!operatorId.equals(invoice.getUploadedBy())) {
                throw new BusinessException(ResultCode.NOT_FOUND, "发票不存在: " + invoiceId);
            }
        } else {
            ExpenseApplication application = applicationMapper.selectScopedById(invoice.getApplyId());
            if (application == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "发票不存在: " + invoiceId);
            }
        }
        byte[] content = storage.fetch(invoice.getObjectKey());
        return new ExpenseInvoiceDownload(invoice.getOriginalName(), invoice.getContentType(), content);
    }

    private static FileKind resolveFileKind(String originalName, byte[] content) {
        int dot = originalName.lastIndexOf('.');
        String extension = dot <= 0 || dot == originalName.length() - 1
                ? "" : originalName.substring(dot + 1).toLowerCase(Locale.ROOT);
        FileKind byExtension = switch (extension) {
            case "pdf" -> FileKind.PDF;
            case "jpg", "jpeg" -> FileKind.JPEG;
            case "png" -> FileKind.PNG;
            default -> null;
        };
        if (byExtension == null) {
            throw badRequest("发票文件仅支持 PDF、JPG、PNG 格式");
        }
        FileKind detected = detectByMagic(content);
        if (detected == null || detected != byExtension) {
            throw badRequest("发票文件内容与扩展名不匹配，仅支持真实的 PDF、JPG、PNG 文件");
        }
        return detected;
    }

    private static FileKind detectByMagic(byte[] content) {
        if (content == null) {
            return null;
        }
        if (content.length >= 5
                && content[0] == '%' && content[1] == 'P' && content[2] == 'D' && content[3] == 'F'
                && content[4] == '-') {
            return FileKind.PDF;
        }
        if (content.length >= 8
                && (content[0] & 0xFF) == 0x89 && content[1] == 'P' && content[2] == 'N' && content[3] == 'G'
                && (content[4] & 0xFF) == 0x0D && (content[5] & 0xFF) == 0x0A
                && (content[6] & 0xFF) == 0x1A && (content[7] & 0xFF) == 0x0A) {
            return FileKind.PNG;
        }
        if (content.length >= 3
                && (content[0] & 0xFF) == 0xFF && (content[1] & 0xFF) == 0xD8 && (content[2] & 0xFF) == 0xFF) {
            return FileKind.JPEG;
        }
        return null;
    }

    private static String sanitizeFilename(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            throw badRequest("发票文件名不能为空");
        }
        String normalized = originalName.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        if (slash >= 0) {
            normalized = normalized.substring(slash + 1);
        }
        normalized = normalized.trim();
        if (normalized.isEmpty()) {
            throw badRequest("发票文件名不能为空");
        }
        if (normalized.length() > MAX_FILENAME_LENGTH) {
            throw badRequest("发票文件名长度不能超过 255");
        }
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                throw badRequest("发票文件名包含非法控制字符");
            }
        }
        return normalized;
    }

    private static String sha256Hex(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", ex);
        }
    }

    private static ExpenseInvoiceView toView(ExpenseInvoice invoice) {
        return new ExpenseInvoiceView(
                invoice.getId(),
                invoice.getApplyId(),
                invoice.getOriginalName(),
                invoice.getContentType(),
                invoice.getSizeBytes() == null ? 0L : invoice.getSizeBytes(),
                invoice.getSha256(),
                toInstant(invoice.getCreatedAt()));
    }

    private static java.time.Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toInstant();
    }

    private static void requireOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }

    private enum FileKind {
        PDF("pdf", "application/pdf"),
        JPEG("jpg", "image/jpeg"),
        PNG("png", "image/png");

        private final String storedExtension;
        private final String contentType;

        FileKind(String storedExtension, String contentType) {
            this.storedExtension = storedExtension;
            this.contentType = contentType;
        }
    }
}