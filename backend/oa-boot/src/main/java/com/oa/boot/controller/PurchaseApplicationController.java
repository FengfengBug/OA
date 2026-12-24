package com.oa.boot.controller;

import java.util.List;

import com.oa.boot.dto.purchase.CreatePurchaseApplicationRequest;
import com.oa.boot.dto.purchase.PurchaseItemRequest;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationDetail;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationSummary;
import com.oa.business.procurement.purchase.dto.PurchaseApplyCommand;
import com.oa.business.procurement.purchase.dto.PurchaseItemCommand;
import com.oa.business.procurement.purchase.dto.PurchaseSubmitResult;
import com.oa.business.procurement.purchase.service.PurchaseApplicationService;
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

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 采购申请接口（Task5.4）：提交采购申请（明细子表、数量×单价金额汇总、多级审批流程启动）与分页/详情查询。
 *
 * <p>权限标识：查询/详情 {@code business:purchase:list}；提交 {@code business:purchase:create}。
 * 提交记录操作日志（模块“采购管理”），读操作不写日志；列表/详情按 {@code @DataPermission} 过滤。</p>
 */
@RestController
@RequestMapping("/api/v1/purchases")
@Validated
@Tag(name = "采购管理", description = "采购申请：明细子表、数量×单价金额汇总、财务多实例会签与金额阈值分支流程")
@SecurityRequirement(name = "bearerAuth")
public class PurchaseApplicationController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final PurchaseApplicationService purchaseApplicationService;

    public PurchaseApplicationController(PurchaseApplicationService purchaseApplicationService) {
        this.purchaseApplicationService = purchaseApplicationService;
    }

    @PostMapping("/applications")
    @PreAuthorize("hasAuthority('business:purchase:create')")
    @OperationLog(module = "采购管理", operation = "提交采购申请", type = OperationType.CREATE)
    @Operation(summary = "提交采购申请",
            description = "需要按钮权限 business:purchase:create；按明细「数量×单价」逐行计算并汇总总金额（不接收客户端总金额），"
                    + "生成采购单号与归档编号；同一事务启动采购流程（默认 purchaseFlow：部门负责人审批 → 财务多实例会签全部同意 → "
                    + "总金额 > 50000 元追加总经理审批）；支持 Idempotency-Key 请求头，同操作人重复提交相同键返回首次结果")
    public Result<PurchaseSubmitResult> submit(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "可选幂等键；同操作人相同键重放首次结果")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CreatePurchaseApplicationRequest request) {
        List<PurchaseItemCommand> items = request.items() == null
                ? List.of()
                : request.items().stream()
                        .map(this::toItemCommand)
                        .toList();
        PurchaseApplyCommand command = new PurchaseApplyCommand(request.title(), request.remark(), items);
        return Result.ok(purchaseApplicationService.submit(command, currentUserId(jwt), idempotencyKey));
    }

    @GetMapping("/applications")
    @PreAuthorize("hasAuthority('business:purchase:list')")
    @Operation(summary = "分页查询采购申请",
            description = "需要按钮权限 business:purchase:list；按当前用户数据权限范围过滤，支持 status、keyword"
                    + "（单号/归档编号/申请人姓名/标题模糊）过滤，按 ID 倒序返回")
    public Result<PageResult<PurchaseApplicationSummary>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(purchaseApplicationService.page(page, size, status, keyword));
    }

    @GetMapping("/applications/{id}")
    @PreAuthorize("hasAuthority('business:purchase:list')")
    @Operation(summary = "查询采购申请详情",
            description = "需要按钮权限 business:purchase:list；受数据权限范围约束，不可见或不存在返回 404；"
                    + "返回主表（含单号、归档编号、审批状态）与采购明细列表")
    public Result<PurchaseApplicationDetail> detail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "采购申请 ID 必须大于 0") Long id) {
        return Result.ok(purchaseApplicationService.getDetail(id, currentUserId(jwt)));
    }

    private PurchaseItemCommand toItemCommand(PurchaseItemRequest item) {
        if (item == null) {
            return null;
        }
        return new PurchaseItemCommand(
                item.itemName(), item.specification(), item.unit(),
                item.quantity(), item.unitPrice(), item.remark());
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