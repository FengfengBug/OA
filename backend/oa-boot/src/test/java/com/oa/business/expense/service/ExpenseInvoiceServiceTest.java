package com.oa.business.expense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;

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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 报销发票服务单元测试（Task5.3）。
 */
class ExpenseInvoiceServiceTest {

    private static final long USER_ID = 20001L;
    private static final long OTHER_USER_ID = 20002L;
    private static final byte[] PDF_BYTES = "%PDF-1.7\n%fake-pdf-content".getBytes(StandardCharsets.UTF_8);
    private static final byte[] JPEG_BYTES = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
    private static final byte[] PNG_BYTES = new byte[] {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D};

    private ExpenseInvoiceMapper invoiceMapper;
    private ExpenseApplicationMapper applicationMapper;
    private ExpenseInvoiceStorage storage;
    private ExpenseInvoiceService service;

    @BeforeEach
    void setUp() {
        invoiceMapper = mock(ExpenseInvoiceMapper.class);
        applicationMapper = mock(ExpenseApplicationMapper.class);
        storage = mock(ExpenseInvoiceStorage.class);
        service = new ExpenseInvoiceService(
                invoiceMapper, applicationMapper, storage, new ExpenseProperties(null, null, null, null, null, null, null, null, null));
        when(invoiceMapper.insert(any(ExpenseInvoice.class))).thenAnswer(invocation -> {
            ExpenseInvoice invoice = invocation.getArgument(0);
            invoice.setId(301L);
            return 1;
        });
    }

    @Test
    void uploadPdfStoresObjectWithRandomKeyAndInsertsMetadata() throws Exception {
        ExpenseInvoiceView view = service.upload(
                new ExpenseInvoiceUploadCommand("C:\\fakepath\\ 差旅发票.pdf ", "text/plain", PDF_BYTES.length, PDF_BYTES),
                USER_ID);

        assertThat(view.id()).isEqualTo(301L);
        assertThat(view.applyId()).isNull();
        assertThat(view.originalName()).isEqualTo("差旅发票.pdf");
        assertThat(view.contentType()).isEqualTo("application/pdf");
        assertThat(view.sizeBytes()).isEqualTo(PDF_BYTES.length);
        assertThat(view.sha256()).isEqualTo(sha256Hex(PDF_BYTES));
        assertThat(view.createdAt()).isNotNull();

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(storage).store(keyCaptor.capture(), eq(PDF_BYTES), eq("application/pdf"));
        assertThat(keyCaptor.getValue()).matches("^expense-invoices/\\d{4}/\\d{2}/[0-9a-f]{32}\\.pdf$");

        ArgumentCaptor<ExpenseInvoice> invoiceCaptor = ArgumentCaptor.forClass(ExpenseInvoice.class);
        verify(invoiceMapper).insert(invoiceCaptor.capture());
        ExpenseInvoice stored = invoiceCaptor.getValue();
        assertThat(stored.getApplyId()).isNull();
        assertThat(stored.getUploadedBy()).isEqualTo(USER_ID);
        assertThat(stored.getOriginalName()).isEqualTo("差旅发票.pdf");
        assertThat(stored.getObjectKey()).isEqualTo(keyCaptor.getValue());
        assertThat(stored.getContentType()).isEqualTo("application/pdf");
        assertThat(stored.getSizeBytes()).isEqualTo(PDF_BYTES.length);
        assertThat(stored.getSha256()).isEqualTo(sha256Hex(PDF_BYTES));
    }

    @Test
    void uploadDetectsJpegAndPngByMagicAndIgnoresClientContentType() {
        ExpenseInvoiceView jpeg = service.upload(
                new ExpenseInvoiceUploadCommand("scan.JPeG", "application/octet-stream", JPEG_BYTES.length, JPEG_BYTES),
                USER_ID);
        ExpenseInvoiceView png = service.upload(
                new ExpenseInvoiceUploadCommand("receipt.png", "application/pdf", PNG_BYTES.length, PNG_BYTES),
                USER_ID);

        assertThat(jpeg.contentType()).isEqualTo("image/jpeg");
        assertThat(png.contentType()).isEqualTo("image/png");
        verify(storage).store(org.mockito.ArgumentMatchers.matches("^expense-invoices/\\d{4}/\\d{2}/[0-9a-f]{32}\\.jpg$"),
                eq(JPEG_BYTES), eq("image/jpeg"));
        verify(storage).store(org.mockito.ArgumentMatchers.matches("^expense-invoices/\\d{4}/\\d{2}/[0-9a-f]{32}\\.png$"),
                eq(PNG_BYTES), eq("image/png"));
    }

    @Test
    void uploadRejectsInvalidFilesBeforeTouchingStorage() {
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.pdf", "application/pdf", 0, new byte[0]), USER_ID),
                "发票文件不能为空");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.pdf", "application/pdf", 100, null), USER_ID),
                "发票文件不能为空");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.docx", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID),
                "发票文件仅支持 PDF、JPG、PNG 格式");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("noext", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID),
                "发票文件仅支持 PDF、JPG、PNG 格式");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("fake.pdf", "application/pdf", JPEG_BYTES.length, JPEG_BYTES),
                        USER_ID),
                "发票文件内容与扩展名不匹配，仅支持真实的 PDF、JPG、PNG 文件");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand(" ", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID),
                "发票文件名不能为空");
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("bad\u0000.pdf", "application/pdf", PDF_BYTES.length, PDF_BYTES),
                        USER_ID),
                "发票文件名包含非法控制字符");
        verifyNoInteractions(storage, invoiceMapper);
    }

    @Test
    void uploadRejectsOversizedFileAndPendingLimit() {
        ExpenseProperties oneMb = new ExpenseProperties(
                null, null, null, null, null, null, null, 1, 50);
        ExpenseInvoiceService oneMbService = new ExpenseInvoiceService(
                invoiceMapper, applicationMapper, storage, oneMb);
        byte[] oversized = new byte[1024 * 1024 + 1];
        oversized[0] = '%';
        oversized[1] = 'P';
        oversized[2] = 'D';
        oversized[3] = 'F';
        oversized[4] = '-';
        assertBadRequest(() -> oneMbService.upload(
                        new ExpenseInvoiceUploadCommand("big.pdf", "application/pdf", oversized.length, oversized), USER_ID),
                "发票文件大小不能超过 1MB");

        when(invoiceMapper.countPendingByUploader(USER_ID)).thenReturn(50);
        assertBadRequest(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.pdf", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID),
                "待提交发票数量已达上限（50 张），请先提交或删除");
        verify(storage, never()).store(anyString(), any(), anyString());
        verify(invoiceMapper, never()).insert(any(ExpenseInvoice.class));
    }

    @Test
    void uploadDoesNotInsertWhenStorageFails() {
        doThrow(new BusinessException(ResultCode.INTERNAL_ERROR, "发票存储服务暂不可用，请稍后重试"))
                .when(storage).store(anyString(), any(), anyString());

        assertThatThrownBy(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.pdf", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessage("发票存储服务暂不可用，请稍后重试");
        verify(invoiceMapper, never()).insert(any(ExpenseInvoice.class));
    }

    @Test
    void uploadCompensatesStoredObjectWhenMetadataInsertFails() {
        when(invoiceMapper.insert(any(ExpenseInvoice.class))).thenThrow(new RuntimeException("db down"));

        assertThatThrownBy(() -> service.upload(
                        new ExpenseInvoiceUploadCommand("a.pdf", "application/pdf", PDF_BYTES.length, PDF_BYTES), USER_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("db down");
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(storage).store(keyCaptor.capture(), eq(PDF_BYTES), eq("application/pdf"));
        verify(storage).delete(keyCaptor.getValue());
    }

    @Test
    void deleteUnboundOwnInvoiceDeletesMetadataThenObject() {
        ExpenseInvoice invoice = invoice(401L, null, USER_ID, "k.pdf");
        when(invoiceMapper.selectById(401L)).thenReturn(invoice);
        when(invoiceMapper.deleteUnbound(401L, USER_ID)).thenReturn(1);

        service.delete(401L, USER_ID);

        verify(invoiceMapper).deleteUnbound(401L, USER_ID);
        verify(storage).delete("k.pdf");
    }

    @Test
    void deleteRejectsBoundInvoiceWithConflictAndForeignInvoiceWithNotFound() {
        when(invoiceMapper.selectById(402L)).thenReturn(invoice(402L, 9L, USER_ID, "k.pdf"));
        assertCode(() -> service.delete(402L, USER_ID), ResultCode.CONFLICT, "发票已关联报销申请，不能删除");
        verify(storage, never()).delete(anyString());

        when(invoiceMapper.selectById(403L)).thenReturn(invoice(403L, null, OTHER_USER_ID, "k2.pdf"));
        assertCode(() -> service.delete(403L, USER_ID), ResultCode.NOT_FOUND, "发票不存在: 403");
        verifyNoInteractions(storage);

        when(invoiceMapper.selectById(404L)).thenReturn(null);
        assertCode(() -> service.delete(404L, USER_ID), ResultCode.NOT_FOUND, "发票不存在: 404");

        // 并发绑定：selectById 时仍未绑定，条件删除时已被绑定
        when(invoiceMapper.selectById(405L)).thenReturn(invoice(405L, null, USER_ID, "k405.pdf"));
        when(invoiceMapper.deleteUnbound(405L, USER_ID)).thenReturn(0);
        when(invoiceMapper.selectById(405L)).thenReturn(invoice(405L, 9L, USER_ID, "k405.pdf"));
        assertCode(() -> service.delete(405L, USER_ID), ResultCode.CONFLICT, "发票已关联报销申请，不能删除");
    }

    @Test
    void downloadUnboundInvoiceOnlyAllowsUploader() {
        when(invoiceMapper.selectById(501L)).thenReturn(invoice(501L, null, USER_ID, "obj/501.pdf"));
        when(storage.fetch("obj/501.pdf")).thenReturn(PDF_BYTES);

        ExpenseInvoiceDownload download = service.download(501L, USER_ID);
        assertThat(download.originalName()).isEqualTo("发票.pdf");
        assertThat(download.contentType()).isEqualTo("application/pdf");
        assertThat(download.content()).isEqualTo(PDF_BYTES);
        verifyNoInteractions(applicationMapper);

        assertCode(() -> service.download(501L, OTHER_USER_ID), ResultCode.NOT_FOUND, "发票不存在: 501");
    }

    @Test
    void downloadBoundInvoiceRequiresDataScopeOnExpenseApplication() {
        when(invoiceMapper.selectById(502L)).thenReturn(invoice(502L, 88L, USER_ID, "obj/502.pdf"));

        when(applicationMapper.selectScopedById(88L)).thenReturn(null);
        assertCode(() -> service.download(502L, OTHER_USER_ID), ResultCode.NOT_FOUND, "发票不存在: 502");
        verify(storage, never()).fetch(anyString());

        ExpenseApplication application = new ExpenseApplication();
        application.setId(88L);
        when(applicationMapper.selectScopedById(88L)).thenReturn(application);
        when(storage.fetch("obj/502.pdf")).thenReturn(PDF_BYTES);
        assertThat(service.download(502L, OTHER_USER_ID).content()).isEqualTo(PDF_BYTES);
    }

    private static ExpenseInvoice invoice(long id, Long applyId, long uploaderId, String objectKey) {
        ExpenseInvoice invoice = new ExpenseInvoice();
        invoice.setId(id);
        invoice.setApplyId(applyId);
        invoice.setUploadedBy(uploaderId);
        invoice.setOriginalName("发票.pdf");
        invoice.setObjectKey(objectKey);
        invoice.setContentType("application/pdf");
        invoice.setSizeBytes(25L);
        invoice.setSha256(sha256Hex(PDF_BYTES));
        invoice.setCreatedAt(LocalDateTime.of(2026, 12, 24, 10, 0));
        return invoice;
    }

    private static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void assertBadRequest(Runnable call, String expectedMessage) {
        assertCode(call::run, ResultCode.BAD_REQUEST, expectedMessage);
    }

    private static void assertCode(ThrowingCall call, ResultCode expectedCode, String expectedMessage) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .hasMessage(expectedMessage)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(expectedCode);
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run();
    }
}