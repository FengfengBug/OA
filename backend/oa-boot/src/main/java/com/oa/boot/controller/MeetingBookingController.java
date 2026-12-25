package com.oa.boot.controller;

import java.time.LocalDate;

import com.oa.boot.dto.meeting.CancelMeetingBookingRequest;
import com.oa.boot.dto.meeting.CreateMeetingBookingRequest;
import com.oa.boot.service.RbacQueryService;
import com.oa.collaboration.meeting.dto.MeetingBookingCommand;
import com.oa.collaboration.meeting.dto.MeetingBookingView;
import com.oa.collaboration.meeting.service.MeetingBookingService;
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

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会议室预约接口（Task7.2）。
 *
 * <p>权限：查询 {@code collaboration:meeting:booking:list}（默认仅本人预约；{@code scope=ALL} 需额外具备
 * {@code collaboration:meeting:booking:manage}）；创建 {@code booking:create}；取消 {@code booking:cancel}
 * （仅预约人本人或具备 {@code booking:manage} 可取消）。写操作记录操作日志（模块“会议室预约”）。</p>
 */
@RestController
@RequestMapping("/api/v1/meeting-bookings")
@Validated
@Tag(name = "会议室预约", description = "会议室预约创建、时间冲突校验、列表查询与取消")
@SecurityRequirement(name = "bearerAuth")
public class MeetingBookingController {

    private static final String PERMISSION_BOOKING_MANAGE = "collaboration:meeting:booking:manage";

    private final MeetingBookingService bookingService;

    private final RbacQueryService rbacQueryService;

    public MeetingBookingController(MeetingBookingService bookingService, RbacQueryService rbacQueryService) {
        this.bookingService = bookingService;
        this.rbacQueryService = rbacQueryService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('collaboration:meeting:booking:list')")
    @Operation(summary = "分页查询会议室预约",
            description = "默认 scope=MINE 仅返回本人预约；scope=ALL 返回全部预约需具备 booking:manage 权限；"
                    + "支持 roomId、status（ALL/BOOKED/CANCELLED）、keyword（编号/主题/说明/预约人/会议室）、date（预约开始日）筛选；按开始时间倒序")
    public Result<PageResult<MeetingBookingView>> page(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "查询范围长度不能超过 16") String scope,
            @RequestParam(required = false) @Positive(message = "会议室 ID 必须大于 0") Long roomId,
            @RequestParam(required = false) @Size(max = 16, message = "预约状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "预约开始日期（yyyy-MM-dd）") LocalDate date) {
        Long userId = currentUserId(jwt);
        boolean canManage = rbacQueryService.hasPermission(PERMISSION_BOOKING_MANAGE);
        return Result.ok(bookingService.pageBookings(page, size, scope, roomId, status, keyword, date, userId, canManage));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('collaboration:meeting:booking:list')")
    @Operation(summary = "查询预约详情", description = "仅预约人本人或具备 booking:manage 权限可查看，否则返回 403/40300；不存在返回 404/40400")
    public Result<MeetingBookingView> detail(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "预约 ID 必须大于 0") Long id) {
        return Result.ok(bookingService.detail(id, currentUserId(jwt), canManage()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('collaboration:meeting:booking:create')")
    @OperationLog(module = "会议室预约", operation = "创建会议室预约", type = OperationType.CREATE)
    @Operation(summary = "创建会议室预约",
            description = "需要按钮权限 collaboration:meeting:booking:create；同一会议室 BOOKED 预约按半开区间 [startTime, endTime) 校验冲突，"
                    + "重叠返回 409/40900；相邻端点（前一场结束=后一场开始）允许；会议室停用不可预约；单次最长 12 小时")
    public Result<MeetingBookingView> create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateMeetingBookingRequest request) {
        MeetingBookingCommand command = new MeetingBookingCommand(
                request.roomId(), request.title(), request.purpose(), request.attendeeCount(),
                request.startTime(), request.endTime());
        return Result.ok(bookingService.createBooking(command, currentUserId(jwt)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('collaboration:meeting:booking:cancel')")
    @OperationLog(module = "会议室预约", operation = "取消会议室预约", type = OperationType.UPDATE)
    @Operation(summary = "取消会议室预约",
            description = "需要按钮权限 collaboration:meeting:booking:cancel；仅预约人本人或具备 booking:manage 可取消；"
                    + "已取消再次调用幂等返回当前预约；取消后释放该时段")
    public Result<MeetingBookingView> cancel(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "预约 ID 必须大于 0") Long id,
            @Valid @RequestBody(required = false) CancelMeetingBookingRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.ok(bookingService.cancelBooking(id, reason, currentUserId(jwt), canManage()));
    }

    private boolean canManage() {
        return rbacQueryService.hasPermission(PERMISSION_BOOKING_MANAGE);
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