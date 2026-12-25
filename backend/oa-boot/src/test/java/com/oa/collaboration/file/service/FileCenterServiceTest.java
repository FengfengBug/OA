package com.oa.collaboration.file.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import com.oa.common.datascope.DataScopeType;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 文件中心服务单元测试（Task7.4）。
 */
class FileCenterServiceTest {

    private static final long OPERATOR_ID = 10L;
    private static final long DEPT_ID = 20L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 30, 0);
    private static final FileScope ALL_SCOPE = new FileScope(DataScopeType.ALL, OPERATOR_ID, List.of());

    private SysFileMapper mapper;
    private FileObjectStorage storage;
    private FileProperties properties;
    private FileCenterService service;

    @BeforeEach
    void setUp() {
        mapper = mock(SysFileMapper.class);
        storage = mock(FileObjectStorage.class);
        properties = FileProperties.defaults();
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.of("Asia/Shanghai")).toInstant(), ZoneId.of("Asia/Shanghai"));
        service = new FileCenterService(mapper, storage, properties, clock);
    }

    @Test
    void uploadStoresObjectAndInsertsMetadata() {
        FileUserProfile profile = profile(OPERATOR_ID, "谢雨峰", "xie", DEPT_ID, "研发部");
        when(mapper.selectActiveUserProfile(OPERATOR_ID)).thenReturn(profile);
        when(mapper.insert(any(SysFile.class))).thenAnswer(inv -> {
            SysFile entity = inv.getArgument(0);
            entity.setId(1001L);
            return 1;
        });

        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);
        FileView view = service.uploadFile(
                new FileUploadCommand("C:\\fakepath\\报告-2026.PDF", content, null, " 合同扫描件 "), OPERATOR_ID);

        assertThat(view.id()).isEqualTo(1001L);
        assertThat(view.originalName()).isEqualTo("报告-2026.PDF");
        assertThat(view.extension()).isEqualTo("pdf");
        assertThat(view.contentType()).isEqualTo("application/pdf");
        assertThat(view.sizeBytes()).isEqualTo(5L);
        assertThat(view.category()).isEqualTo("GENERAL");
        assertThat(view.uploaderId()).isEqualTo(OPERATOR_ID);
        assertThat(view.uploaderName()).isEqualTo("谢雨峰");
        assertThat(view.deptId()).isEqualTo(DEPT_ID);
        assertThat(view.deptName()).isEqualTo("研发部");
        assertThat(view.remark()).isEqualTo("合同扫描件");
        assertThat(view.createdAt()).isEqualTo(NOW);

        ArgumentCaptor<SysFile> captor = ArgumentCaptor.forClass(SysFile.class);
        verify(mapper).insert(captor.capture());
        SysFile saved = captor.getValue();
        assertThat(saved.getObjectKey()).matches("file-center/2026/12/[0-9a-f]{32}\\.pdf");
        assertThat(saved.getSha256()).isEqualTo("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824");
        assertThat(saved.getDeleted()).isZero();
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getUpdatedAt()).isEqualTo(NOW);
        verify(storage).store(saved.getObjectKey(), content, "application/pdf");
    }

    @Test
    void uploadRejectsInvalidInputsWithoutTouchingStorage() {
        when(mapper.selectActiveUserProfile(OPERATOR_ID)).thenReturn(profile(OPERATOR_ID, "谢雨峰", "xie", DEPT_ID, "研发部"));

        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a.pdf", new byte[0], null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a.exe", new byte[] {1}, null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a", new byte[] {1}, null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a.pdf", new byte[20 * 1024 * 1024 + 1], null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a.pdf", new byte[] {1}, "UNKNOWN", null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("a.pdf", new byte[] {1}, null, "备".repeat(201)), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("文".repeat(198) + ".pdf", new byte[] {1}, null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(
                new FileUploadCommand("   ", new byte[] {1}, null, null), OPERATOR_ID));
        assertBadRequest(() -> service.uploadFile(null, OPERATOR_ID));

        BusinessException noUser = catchBusiness(() -> service.uploadFile(
                new FileUploadCommand("a.pdf", new byte[] {1}, null, null), 999L));
        assertThat(noUser.getResultCode()).isEqualTo(ResultCode.FORBIDDEN);

        verify(storage, never()).store(any(), any(), any());
        verify(mapper, never()).insert(any(SysFile.class));
    }

    @Test
    void uploadCleansUpStoredObjectWhenMetadataInsertFails() {
        when(mapper.selectActiveUserProfile(OPERATOR_ID)).thenReturn(profile(OPERATOR_ID, "谢雨峰", "xie", DEPT_ID, "研发部"));
        when(mapper.insert(any(SysFile.class))).thenThrow(new RuntimeException("db down"));

        BusinessException ex = catchBusiness(() -> service.uploadFile(
                new FileUploadCommand("a.xlsx", new byte[] {1, 2}, "ATTENDANCE", null), OPERATOR_ID));

        assertThat(ex.getResultCode()).isEqualTo(ResultCode.INTERNAL_ERROR);
        assertThat(ex.getMessage()).contains("保存文件元数据失败");
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(storage).store(keyCaptor.capture(), any(), any());
        verify(storage).delete(keyCaptor.getValue());
    }

    @Test
    void pageFilesAppliesScopeFiltersAndMapsViews() {
        SysFile entity = entity(1L, "制度.pdf", OPERATOR_ID, DEPT_ID);
        Page<SysFile> page = new Page<>(1, 10);
        page.setRecords(List.of(entity));
        page.setTotal(1L);
        when(mapper.selectFilePage(any(Page.class), eq("ALL"), eq(OPERATOR_ID), anyList(), eq("制度"), eq("CONTRACT")))
                .thenReturn(page);

        PageResult<FileView> result = service.pageFiles(1, 10, "  制度  ", "contract", ALL_SCOPE);

        assertThat(result.total()).isEqualTo(1L);
        assertThat(result.page()).isEqualTo(1L);
        assertThat(result.size()).isEqualTo(10L);
        assertThat(result.records()).hasSize(1);
        assertThat(result.records().get(0).originalName()).isEqualTo("制度.pdf");
        verify(mapper).selectFilePage(any(Page.class), eq("ALL"), eq(OPERATOR_ID), eq(List.of()),
                eq("制度"), eq("CONTRACT"));
    }

    @Test
    void pageFilesShortCircuitsForNoScopeAndValidatesParameters() {
        PageResult<FileView> none = service.pageFiles(1, 10, null, null, FileScope.none());
        assertThat(none.total()).isZero();
        assertThat(none.records()).isEmpty();
        verify(mapper, never()).selectFilePage(any(), any(), any(), any(), any(), any());

        PageResult<FileView> selfNeedsUser = service.pageFiles(
                1, 10, null, null, new FileScope(DataScopeType.SELF, null, List.of()));
        assertThat(selfNeedsUser.total()).isZero();

        assertBadRequest(() -> service.pageFiles(0, 10, null, null, ALL_SCOPE));
        assertBadRequest(() -> service.pageFiles(1, 101, null, null, ALL_SCOPE));
        assertBadRequest(() -> service.pageFiles(1, 10, "字".repeat(65), null, ALL_SCOPE));
        assertBadRequest(() -> service.pageFiles(1, 10, null, "BAD", ALL_SCOPE));
    }

    @Test
    void downloadReturnsVisibleContentAndHidesInvisibleFiles() {
        SysFile entity = entity(7L, "报告.pdf", OPERATOR_ID, DEPT_ID);
        byte[] content = "pdf-bytes".getBytes(StandardCharsets.UTF_8);
        when(mapper.selectVisibleById(7L, "ALL", OPERATOR_ID, List.of())).thenReturn(entity);
        when(storage.fetch(entity.getObjectKey())).thenReturn(content);

        FileDownload download = service.downloadFile(7L, ALL_SCOPE);

        assertThat(download.originalName()).isEqualTo("报告.pdf");
        assertThat(download.contentType()).isEqualTo("application/pdf");
        assertThat(download.extension()).isEqualTo("pdf");
        assertThat(download.content()).isEqualTo(content);

        BusinessException invisible = catchBusiness(() -> service.downloadFile(8L, ALL_SCOPE));
        assertThat(invisible.getResultCode()).isEqualTo(ResultCode.NOT_FOUND);
        assertThat(invisible.getMessage()).isEqualTo("文件不存在");
        BusinessException noScope = catchBusiness(() -> service.downloadFile(7L, FileScope.none()));
        assertThat(noScope.getResultCode()).isEqualTo(ResultCode.NOT_FOUND);
        assertBadRequest(() -> service.downloadFile(0L, ALL_SCOPE));
        verify(storage, never()).fetch("missing-key");
    }

    @Test
    void deleteAllowsUploaderOrManagerAndRejectsOthers() {
        SysFile file = entity(9L, "a.pdf", OPERATOR_ID, DEPT_ID);
        when(mapper.selectVisibleById(9L, "ALL", OPERATOR_ID, List.of())).thenReturn(file);
        when(mapper.softDelete(eq(9L), eq(NOW))).thenReturn(1);

        service.deleteFile(9L, OPERATOR_ID, ALL_SCOPE, false);

        verify(mapper).softDelete(9L, NOW);
        verify(storage).delete(file.getObjectKey());

        SysFile other = entity(10L, "b.pdf", 99L, DEPT_ID);
        when(mapper.selectVisibleById(10L, "ALL", OPERATOR_ID, List.of())).thenReturn(other);
        when(mapper.softDelete(eq(10L), eq(NOW))).thenReturn(1);
        service.deleteFile(10L, OPERATOR_ID, ALL_SCOPE, true);
        verify(mapper).softDelete(10L, NOW);
        verify(storage).delete(other.getObjectKey());

        SysFile forbidden = entity(11L, "c.pdf", 99L, DEPT_ID);
        when(mapper.selectVisibleById(11L, "ALL", OPERATOR_ID, List.of())).thenReturn(forbidden);
        BusinessException ex = catchBusiness(() -> service.deleteFile(11L, OPERATOR_ID, ALL_SCOPE, false));
        assertThat(ex.getResultCode()).isEqualTo(ResultCode.FORBIDDEN);
        verify(mapper, never()).softDelete(eq(11L), any());
    }

    @Test
    void deleteStillSucceedsWhenObjectRemovalFails() {
        SysFile file = entity(12L, "d.pdf", OPERATOR_ID, DEPT_ID);
        when(mapper.selectVisibleById(12L, "ALL", OPERATOR_ID, List.of())).thenReturn(file);
        when(mapper.softDelete(eq(12L), eq(NOW))).thenReturn(1);
        org.mockito.Mockito.doThrow(new BusinessException(ResultCode.INTERNAL_ERROR, "minio down"))
                .when(storage).delete(file.getObjectKey());

        service.deleteFile(12L, OPERATOR_ID, ALL_SCOPE, false);

        verify(mapper).softDelete(12L, NOW);
        verify(storage).delete(file.getObjectKey());
    }

    @Test
    void filePropertiesValidateDefaultsAndOverrides() {
        FileProperties defaults = FileProperties.defaults();
        assertThat(defaults.maxSizeMb()).isEqualTo(20);
        assertThat(defaults.maxSizeBytes()).isEqualTo(20L * 1024 * 1024);
        assertThat(defaults.isAllowedExtension("PDF")).isTrue();
        assertThat(defaults.isAllowedExtension("exe")).isFalse();

        FileProperties custom = new FileProperties(5, List.of(".TXT", "pdf"));
        assertThat(custom.maxSizeMb()).isEqualTo(5);
        assertThat(custom.allowedExtensions()).containsExactly("txt", "pdf");
        assertThat(custom.isAllowedExtension("Txt")).isTrue();

        assertThatThrownBy(() -> new FileProperties(0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FileProperties(101, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FileProperties(5, List.of("../bad"))).isInstanceOf(IllegalArgumentException.class);
    }

    // ---------------------------------------------------------------------

    private static FileUserProfile profile(Long userId, String realName, String username, Long deptId, String deptName) {
        FileUserProfile profile = new FileUserProfile();
        profile.setUserId(userId);
        profile.setRealName(realName);
        profile.setUsername(username);
        profile.setDeptId(deptId);
        profile.setDeptName(deptName);
        return profile;
    }

    private static SysFile entity(Long id, String name, Long uploaderId, Long deptId) {
        SysFile entity = new SysFile();
        entity.setId(id);
        entity.setOriginalName(name);
        entity.setExtension("pdf");
        entity.setContentType("application/pdf");
        entity.setSizeBytes(9L);
        entity.setSha256("a".repeat(64));
        entity.setCategory("GENERAL");
        entity.setObjectKey("file-center/2026/12/key-" + id + ".pdf");
        entity.setUploaderId(uploaderId);
        entity.setUploaderName("上传人");
        entity.setDeptId(deptId);
        entity.setDeptName("研发部");
        entity.setDeleted(0);
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static BusinessException catchBusiness(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(action);
        assertThat(thrown).isInstanceOf(BusinessException.class);
        return (BusinessException) thrown;
    }

    private static void assertBadRequest(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        BusinessException ex = catchBusiness(action);
        assertThat(ex.getResultCode()).isEqualTo(ResultCode.BAD_REQUEST);
    }
}