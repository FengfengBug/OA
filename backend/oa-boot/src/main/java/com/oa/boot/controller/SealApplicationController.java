package com.oa.boot.controller;

import com.oa.boot.dto.seal.CreateSealApplicationRequest;
import com.oa.business.procurement.seal.dto.SealApplicationDetail;
import com.oa.business.procurement.seal.dto.SealApplicationSummary;
import com.oa.business.procurement.seal.dto.SealApplyCommand;
import com.oa.business.procurement.seal.dto.SealSubmitResult;
import com.oa.business.procurement.seal.service.SealApplicationService;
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
 * 用印申请接口（Task5.4）：提交用印申请（印章类型、文件、份数、用印日期、合同金额阈值分支与多级会签流程启动）
 * 与分页/详情查询。
 *
 * <p>权限标识：查询/详情 {@code business:seal:list}；提交 {@code business:seal:create}。
 * 提交记录操作日志（模块“用印管理”），读操作不写日志；列表/详情按 {@code @DataPermission} 过滤。</p>
 */
@RestController
@RequestMapping("/api/v1/seals")
@Validated
@Tag(name = "用印管理", description = "用印申请：印章类型、合同金额阈值分支、财务多实例会签与归档编号")
@SecurityRequirement(name = "bearerAuth")
public class SealApplicationController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final SealApplicationService sealApplicationService;

    public SealApplicationController(SealApplicationService sealApplicationService) {
        this.sealApplicationService = sealApplicationService;
    }

    @PostMapping("/applications")
    @PreAuthorize("hasAuthority('business:seal:create')")
    @OperationLog(module = "用印管理", operation = "提交用印申请", type = OperationType.CREATE)
    @Operation(summary = "提交用印申请",
            description = "需要按钮权限 business:seal:create；校验印章类型、用印文件、份数、用印日期与合同金额，"
                    + "生成用印单号与归档编号；同一事务启动用印流程（默认 sealFlow：部门负责人审批 → 财务多实例会签全部同意 → "
                    + "合同金额 > 50000 元追加总经理审批）；支持 Idempotency-Key 请求头，同操作人重复提交相同键返回首次结果")
    public Result<SealSubmitResult> submit(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "可选幂等键；同操作人相同键重放首次结果")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CreateSealApplicationRequest request) {
        SealApplyCommand command = new SealApplyCommand(
                request.title(), request.sealType(), request.documentName(), request.copies(),
                request.useDate(), request.contractAmount(), request.counterparty(), request.remark());
        return Result.ok(sealApplicationService.submit(command, currentUserId(jwt), idempotencyKey));
    }

    @GetMapping("/applications")
    @PreAuthorize("hasAuthority('business:seal:list')")
    @Operation(summary = "分页查询用印申请",
            description = "需要按钮权限 business:seal:list；按当前用户数据权限范围过滤，支持 status、sealType、keyword"
                    + "（单号/归档编号/申请人姓名/标题/文件名称模糊）过滤，按 ID 倒序返回")
    public Result<PageResult<SealApplicationSummary>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 16, message = "用印类型长度不能超过 16") String sealType,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(sealApplicationService.page(page, size, status, sealType, keyword));
    }

    @GetMapping("/applications/{id}")
    @PreAuthorize("hasAuthority('business:seal:list')")
    @Operation(summary = "查询用印申请详情",
            description = "需要按钮权限 business:seal:list；受数据权限范围约束，不可见或不存在返回 404；"
                    + "返回用印主表（含单号、归档编号、印章类型、份数、用印日期、合同金额与审批状态）")
    public Result<SealApplicationDetail> detail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "用印申请 ID 必须大于 0") Long id) {
        return Result.ok(sealApplicationService.getDetail(id, currentUserId(jwt)));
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