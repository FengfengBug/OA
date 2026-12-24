package com.oa.boot.controller;

import com.oa.boot.dto.leave.CancelLeaveApplicationRequest;
import com.oa.boot.dto.leave.CreateLeaveApplicationRequest;
import com.oa.business.leave.dto.LeaveApplicationDetail;
import com.oa.business.leave.dto.LeaveApplicationSummary;
import com.oa.business.leave.dto.LeaveApplyCommand;
import com.oa.business.leave.dto.LeaveBalanceView;
import com.oa.business.leave.dto.LeaveCancelCommand;
import com.oa.business.leave.dto.LeaveSubmitResult;
import com.oa.business.leave.service.LeaveApplicationService;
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
 * 请假申请接口（Task5.2）：提交申请（主子表 + 年假冻结 + 流程启动）、分页/详情查询、销假、我的年假余额。
 *
 * <p>权限标识：查询与余额 {@code business:leave:list}、提交申请 {@code business:leave:create}、
 * 办理销假 {@code business:leave:cancel}。写操作记录操作日志（模块“请假管理”），读操作不写日志；
 * 列表/详情/销假均经 {@code @DataPermission} 按本人/本部门/本部门及下级/全公司范围过滤。</p>
 */
@RestController
@RequestMapping("/api/v1/leave")
@Validated
@Tag(name = "请假管理", description = "请假申请：主子表、年假余额冻结、销假与流程启动")
@SecurityRequirement(name = "bearerAuth")
public class LeaveApplicationController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final LeaveApplicationService leaveApplicationService;

    public LeaveApplicationController(LeaveApplicationService leaveApplicationService) {
        this.leaveApplicationService = leaveApplicationService;
    }

    @PostMapping("/applications")
    @PreAuthorize("hasAuthority('business:leave:create')")
    @OperationLog(module = "请假管理", operation = "提交请假申请", type = OperationType.CREATE)
    @Operation(summary = "提交请假申请",
            description = "需要按钮权限 business:leave:create；按工作日展开明细写入主子表，ANNUAL 年假原子冻结对应天数，"
                    + "并在同一事务内启动请假流程（默认 leaveFlow：部门负责人审批，天数 > 3 增加总经理审批）；"
                    + "支持 Idempotency-Key 请求头，同操作人重复提交相同键返回首次结果且不重复扣减/启动流程")
    public Result<LeaveSubmitResult> submit(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "可选幂等键；同操作人相同键在有效期内重放首次结果")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody CreateLeaveApplicationRequest request) {
        LeaveApplyCommand command = new LeaveApplyCommand(
                request.leaveType(), request.startDate(), request.endDate(),
                request.startPeriod(), request.endPeriod(), request.reason(),
                request.contactPhone(), request.handoverRemark());
        return Result.ok(leaveApplicationService.submit(command, currentUserId(jwt), idempotencyKey));
    }

    @GetMapping("/applications")
    @PreAuthorize("hasAuthority('business:leave:list')")
    @Operation(summary = "分页查询请假申请",
            description = "需要按钮权限 business:leave:list；按当前用户数据权限范围过滤，支持 status、leaveType、"
                    + "keyword（单号/申请人姓名模糊）过滤，按 ID 倒序返回")
    public Result<PageResult<LeaveApplicationSummary>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 16, message = "请假类型长度不能超过 16") String leaveType,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(leaveApplicationService.page(page, size, status, leaveType, keyword));
    }

    @GetMapping("/applications/{id}")
    @PreAuthorize("hasAuthority('business:leave:list')")
    @Operation(summary = "查询请假申请详情",
            description = "需要按钮权限 business:leave:list；受数据权限范围约束，不可见或不存在返回 404；返回主表、明细与流程/销假信息")
    public Result<LeaveApplicationDetail> detail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "请假申请 ID 必须大于 0") Long id) {
        return Result.ok(leaveApplicationService.getDetail(id, currentUserId(jwt)));
    }

    @PostMapping("/applications/{id}/cancel")
    @PreAuthorize("hasAuthority('business:leave:cancel')")
    @OperationLog(module = "请假管理", operation = "办理销假", type = OperationType.UPDATE)
    @Operation(summary = "办理销假",
            description = "需要按钮权限 business:leave:cancel；仅申请人本人且审批通过（APPROVED）的请假申请可办理；"
                    + "按实际结束日期/时段计算未使用天数并置为 CLOSED，年假申请原子恢复 used_days；"
                    + "重复销假或状态不符返回 409")
    public Result<LeaveApplicationDetail> cancel(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "请假申请 ID 必须大于 0") Long id,
            @Valid @RequestBody CancelLeaveApplicationRequest request) {
        LeaveCancelCommand command = new LeaveCancelCommand(
                request.actualEndDate(), request.actualEndPeriod(), request.reason());
        return Result.ok(leaveApplicationService.cancel(id, command, currentUserId(jwt)));
    }

    @GetMapping("/balances/me")
    @PreAuthorize("hasAuthority('business:leave:list')")
    @Operation(summary = "查询我的年假余额",
            description = "需要按钮权限 business:leave:list；year 默认当前自然年；未初始化时按默认年度额度返回 availableDays 且 initialized=false")
    public Result<LeaveBalanceView> myBalance(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @Min(value = 2000, message = "余额年度不能早于 2000")
            @Max(value = 2100, message = "余额年度不能晚于 2100") Integer year) {
        return Result.ok(leaveApplicationService.getMyBalance(currentUserId(jwt), year));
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