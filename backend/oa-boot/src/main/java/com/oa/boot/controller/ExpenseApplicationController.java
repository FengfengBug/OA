package com.oa.boot.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.oa.boot.dto.expense.CreateExpenseApplicationRequest;
import com.oa.boot.dto.expense.ExpenseItemRequest;
import com.oa.business.expense.dto.ExpenseApplicationDetail;
import com.oa.business.expense.dto.ExpenseApplicationSummary;
import com.oa.business.expense.dto.ExpenseApplyCommand;
import com.oa.business.expense.dto.ExpenseInvoiceDownload;
import com.oa.business.expense.dto.ExpenseInvoiceUploadCommand;
import com.oa.business.expense.dto.ExpenseInvoiceView;
import com.oa.business.expense.dto.ExpenseItemCommand;
import com.oa.business.expense.dto.ExpenseSubmitResult;
import com.oa.business.expense.service.ExpenseApplicationService;
import com.oa.business.expense.service.ExpenseInvoiceService;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 报销申请接口（Task5.3）：发票上传/下载/删除、报销提交（明细子表 + 金额汇总 + 流程启动）
 * 与分页/详情查询。
 *
 * <p>权限标识：查询/详情/下载 {@code business:expense:list}；上传/删除发票与提交报销
 * {@code business:expense:create}。写操作记录操作日志（模块“报销管理”），读操作不写日志；
 * 列表/详情按 {@code @DataPermission} 过滤，发票访问按未绑定仅上传人、已绑定随报销申请数据权限校验。</p>
 */
@RestController
@RequestMapping("/api/v1/expenses")
@Validated
@Tag(name = "报销管理", description = "报销申请：明细子表、发票 MinIO 上传/下载、金额汇总与流程启动")
@SecurityRequirement(name = "bearerAuth")
public class ExpenseApplicationController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final ExpenseApplicationService expenseApplicationService;
    private final ExpenseInvoiceService expenseInvoiceService;

    public ExpenseApplicationController(
            ExpenseApplicationService expenseApplicationService,
            ExpenseInvoiceService expenseInvoiceService) {
        this.expenseApplicationService = expenseApplicationService;
        this.expenseInvoiceService = expenseInvoiceService;
    }

    @PostMapping("/applications")
    @PreAuthorize("hasAuthority('business:expense:create')")
    @OperationLog(module = "报销管理", operation = "提交报销申请", type = OperationType.CREATE)
    @Operation(summary = "提交报销申请",
            description = "需要按钮权限 business:expense:create；按明细子表汇总总金额（不接收客户端总金额），"
                    + "校验并原子绑定本人已上传的发票，在同一事务内启动报销流程（默认 expenseFlow：部门负责人审批，"
                    + "金额 > 5000 元再进入财务会签）；支持 Idempotency-Key 请求头，同操作人重复提交相同键返回首次结果")
    public Result<ExpenseSubmitResult> submit(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "可选幂等键；同操作人相同键重放首次结果")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CreateExpenseApplicationRequest request) {
        List<ExpenseItemCommand> items = request.items() == null
                ? List.of()
                : request.items().stream()
                        .map(this::toItemCommand)
                        .toList();
        ExpenseApplyCommand command = new ExpenseApplyCommand(
                request.title(), request.remark(), items, request.invoiceIds());
        return Result.ok(expenseApplicationService.submit(command, currentUserId(jwt), idempotencyKey));
    }

    @GetMapping("/applications")
    @PreAuthorize("hasAuthority('business:expense:list')")
    @Operation(summary = "分页查询报销申请",
            description = "需要按钮权限 business:expense:list；按当前用户数据权限范围过滤，支持 status、paymentStatus、"
                    + "keyword（单号/申请人姓名/标题模糊）过滤，按 ID 倒序返回")
    public Result<PageResult<ExpenseApplicationSummary>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 16, message = "打款状态长度不能超过 16")
            String paymentStatus,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(expenseApplicationService.page(page, size, status, paymentStatus, keyword));
    }

    @GetMapping("/applications/{id}")
    @PreAuthorize("hasAuthority('business:expense:list')")
    @Operation(summary = "查询报销申请详情",
            description = "需要按钮权限 business:expense:list；受数据权限范围约束，不可见或不存在返回 404；"
                    + "返回主表、费用明细与发票元数据（不含 MinIO 对象键）")
    public Result<ExpenseApplicationDetail> detail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "报销申请 ID 必须大于 0") Long id) {
        return Result.ok(expenseApplicationService.getDetail(id, currentUserId(jwt)));
    }

    @PostMapping(value = "/invoices", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('business:expense:create')")
    @OperationLog(module = "报销管理", operation = "上传发票", type = OperationType.CREATE)
    @Operation(summary = "上传报销发票",
            description = "需要按钮权限 business:expense:create；multipart/form-data 字段名 file；仅接受真实 PDF/JPG/PNG"
                    + "（魔数校验且扩展名匹配，默认最大 10MB）；服务端生成随机对象键存入 MinIO，返回发票 ID 与元数据"
                    + "（applyId 为空，提交报销申请时通过 invoiceIds 绑定）")
    public Result<ExpenseInvoiceView> uploadInvoice(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "发票文件（PDF/JPG/PNG，默认最大 10MB）")
            @RequestPart("file") MultipartFile file) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "读取上传文件失败");
        }
        ExpenseInvoiceUploadCommand command = new ExpenseInvoiceUploadCommand(
                file.getOriginalFilename(), file.getContentType(), file.getSize(), content);
        return Result.ok(expenseInvoiceService.upload(command, currentUserId(jwt)));
    }

    @DeleteMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('business:expense:create')")
    @OperationLog(module = "报销管理", operation = "删除发票", type = OperationType.DELETE)
    @Operation(summary = "删除未绑定发票",
            description = "需要按钮权限 business:expense:create；仅上传人本人且尚未关联报销申请的发票可删除，"
                    + "同时删除数据库元数据与 MinIO 对象；已绑定返回 409，非本人或不存在统一返回 404")
    public Result<Void> deleteInvoice(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "发票 ID 必须大于 0") Long id) {
        expenseInvoiceService.delete(id, currentUserId(jwt));
        return Result.ok(null);
    }

    @GetMapping("/invoices/{id}/download")
    @PreAuthorize("hasAuthority('business:expense:list')")
    @Operation(summary = "下载报销发票",
            description = "需要按钮权限 business:expense:list；未绑定发票仅上传人可下载，已绑定发票须对所属报销申请"
                    + "具备数据权限；访问受限统一返回 404；响应为文件二进制流并带 Content-Disposition")
    public ResponseEntity<byte[]> downloadInvoice(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "发票 ID 必须大于 0") Long id) {
        ExpenseInvoiceDownload download = expenseInvoiceService.download(id, currentUserId(jwt));
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(download.originalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(download.contentType()))
                .contentLength(download.content().length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(download.content());
    }

    private ExpenseItemCommand toItemCommand(ExpenseItemRequest item) {
        if (item == null) {
            return null;
        }
        return new ExpenseItemCommand(
                item.expenseDate(), item.category(), item.description(), item.amount(), item.remark());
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