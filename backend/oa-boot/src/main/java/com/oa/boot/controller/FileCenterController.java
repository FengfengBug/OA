package com.oa.boot.controller;

import java.io.IOException;

import com.oa.boot.datascope.DataScopeService;
import com.oa.boot.service.RbacQueryService;
import com.oa.collaboration.file.dto.FileDownload;
import com.oa.collaboration.file.dto.FileScope;
import com.oa.collaboration.file.dto.FileUploadCommand;
import com.oa.collaboration.file.dto.FileView;
import com.oa.collaboration.file.service.FileCenterService;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.datascope.DataScopeContext;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件中心接口（Task7.4）。
 *
 * <p>文件内容存储于 MinIO，元数据存储于 {@code sys_file}；列表、下载、删除均按数据范围过滤。
 * 权限：查询 {@code collaboration:file:list}、上传 {@code collaboration:file:upload}、下载 {@code collaboration:file:download}、
 * 删除 {@code collaboration:file:delete}；具备 {@code collaboration:file:manage} 时可删除数据范围内他人的文件。
 * 写操作记录操作日志（模块“文件中心”）。</p>
 */
@RestController
@RequestMapping("/api/v1/files")
@Validated
@Tag(name = "文件中心", description = "MinIO 文件上传、分页查询、下载与删除")
@SecurityRequirement(name = "bearerAuth")
public class FileCenterController {

    private static final String PERMISSION_FILE_MANAGE = "collaboration:file:manage";

    private final FileCenterService fileCenterService;
    private final DataScopeService dataScopeService;
    private final RbacQueryService rbacQueryService;

    public FileCenterController(FileCenterService fileCenterService,
            DataScopeService dataScopeService,
            RbacQueryService rbacQueryService) {
        this.fileCenterService = fileCenterService;
        this.dataScopeService = dataScopeService;
        this.rbacQueryService = rbacQueryService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('collaboration:file:list')")
    @Operation(summary = "分页查询文件",
            description = "需要 collaboration:file:list；按当前用户数据范围过滤（ALL 全部 / SELF 本人上传 / DEPT 与 DEPT_AND_CHILD 部门范围）；"
                    + "支持 keyword（文件名/上传人/备注）与 category 筛选，按上传时间倒序")
    public Result<PageResult<FileView>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword,
            @RequestParam(required = false) @Size(max = 16, message = "文件分类长度不能超过 16") String category) {
        return Result.ok(fileCenterService.pageFiles(page, size, keyword, category, currentScope()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('collaboration:file:upload')")
    @OperationLog(module = "文件中心", operation = "上传文件", type = OperationType.CREATE)
    @Operation(summary = "上传文件",
            description = "需要 collaboration:file:upload；multipart 字段 file（必填）、category（可空，默认 GENERAL）、remark（可空，≤200 字）；"
                    + "单文件上限默认 20 MB，扩展名白名单校验，对象键由服务端生成；上传人/部门快照用于数据范围过滤")
    public Result<FileView> upload(
            @AuthenticationPrincipal Jwt jwt,
            @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) @Size(max = 16, message = "文件分类长度不能超过 16") String category,
            @RequestParam(required = false) @Size(max = 200, message = "备注长度不能超过 200 个字符") String remark) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "读取上传文件失败，请重试");
        }
        FileUploadCommand command = new FileUploadCommand(file.getOriginalFilename(), content, category, remark);
        return Result.ok(fileCenterService.uploadFile(command, currentUserId(jwt)));
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("hasAuthority('collaboration:file:download')")
    @Operation(summary = "下载文件",
            description = "需要 collaboration:file:download；仅数据范围内可见文件可下载，否则返回 404/40400；响应为二进制流（Content-Type 为文件真实类型，不使用 Content-Disposition）。"
                    + "浏览器 fetch 对携带 Content-Disposition 的 PDF 等二进制响应会转入下载流程导致请求挂起，前端统一通过 Blob 读取后按文件列表中的 originalName 保存")
    public ResponseEntity<byte[]> download(
            @PathVariable @Positive(message = "文件 ID 必须大于 0") Long id) {
        FileDownload download = fileCenterService.downloadFile(id, currentScope());
        MediaType mediaType = MediaType.parseMediaType(download.contentType());
        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(download.content().length)
                .header("X-Content-Type-Options", "nosniff")
                .body(download.content());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('collaboration:file:delete')")
    @OperationLog(module = "文件中心", operation = "删除文件", type = OperationType.DELETE)
    @Operation(summary = "删除文件",
            description = "需要 collaboration:file:delete；仅上传人本人或具备 collaboration:file:manage 且数据范围可见时可删除，否则 403/40300；"
                    + "不可见或不存在返回 404/40400；元数据软删除，MinIO 对象删除为尽力而为")
    public Result<Void> delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "文件 ID 必须大于 0") Long id) {
        boolean canManage = rbacQueryService.hasPermission(PERMISSION_FILE_MANAGE);
        fileCenterService.deleteFile(id, currentUserId(jwt), currentScope(), canManage);
        return Result.ok();
    }

    private FileScope currentScope() {
        DataScopeContext context = dataScopeService.currentScope();
        return new FileScope(context.scope(), context.userId(), context.deptIds());
    }

    private Long currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        try {
            long userId = Long.parseLong(jwt.getSubject());
            if (userId <= 0) {
                throw new NumberFormatException("non-positive");
            }
            return userId;
        } catch (NumberFormatException ex) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "登录用户信息无效");
        }
    }
}