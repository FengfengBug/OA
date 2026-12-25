package com.oa.boot.controller;

import java.util.List;

import com.oa.boot.datascope.DataScopeService;
import com.oa.boot.dto.attendance.SaveAttendanceRecordRequest;
import com.oa.business.attendance.dto.AnnualLeaveMineView;
import com.oa.business.attendance.dto.AnnualLeaveStatsView;
import com.oa.business.attendance.dto.AttendanceEmployee;
import com.oa.business.attendance.dto.AttendanceMonthView;
import com.oa.business.attendance.dto.AttendanceMonthlyStatsView;
import com.oa.business.attendance.dto.AttendanceRecordCommand;
import com.oa.business.attendance.dto.AttendanceRecordView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.business.attendance.service.AttendanceService;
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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤与年假统计接口（Task7.3）。
 *
 * <p>权限：个人考勤/年假 {@code business:attendance:list}；打卡 {@code business:attendance:clock}；
 * 考勤管理与月度汇总 {@code business:attendance:manage}；全员年假统计 {@code business:attendance:annual:stats}。
 * 管理端查询通过 {@link DataScopeService} 按当前用户数据范围（本人/本部门/本部门及下级/全公司）过滤。
 * 写操作记录操作日志（模块“考勤管理”）。</p>
 */
@RestController
@RequestMapping("/api/v1/attendance")
@Validated
@Tag(name = "考勤与年假统计", description = "员工打卡、考勤记录维护、月度考勤汇总与年假统计")
@SecurityRequirement(name = "bearerAuth")
public class AttendanceController {

    private final AttendanceService attendanceService;

    private final DataScopeService dataScopeService;

    public AttendanceController(AttendanceService attendanceService, DataScopeService dataScopeService) {
        this.attendanceService = attendanceService;
        this.dataScopeService = dataScopeService;
    }

    @GetMapping("/records/me")
    @PreAuthorize("hasAuthority('business:attendance:list')")
    @Operation(summary = "查询本人月度考勤", description = "需要 business:attendance:list；month 缺省当前月（yyyy-MM）；返回记录列表、月度汇总与当天记录")
    public Result<AttendanceMonthView> myMonth(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false)
            @Parameter(description = "月份（yyyy-MM，缺省当前月）") String month) {
        return Result.ok(attendanceService.myMonth(month, currentUserId(jwt)));
    }

    @PostMapping("/clock-in")
    @PreAuthorize("hasAuthority('business:attendance:clock')")
    @OperationLog(module = "考勤管理", operation = "上班打卡", type = OperationType.CREATE)
    @Operation(summary = "上班打卡", description = "以服务器当前时间生成当天考勤记录；晚于标准上班时间（含宽限）自动标记 LATE；当天已打卡返回 409/40900")
    public Result<AttendanceRecordView> clockIn(@AuthenticationPrincipal Jwt jwt) {
        return Result.ok(attendanceService.clockIn(currentUserId(jwt)));
    }

    @PostMapping("/clock-out")
    @PreAuthorize("hasAuthority('business:attendance:clock')")
    @OperationLog(module = "考勤管理", operation = "下班打卡", type = OperationType.UPDATE)
    @Operation(summary = "下班打卡", description = "必须已完成当天上班打卡；早于标准下班时间（含宽限）自动记录早退分钟；状态优先级 LATE > EARLY_LEAVE > NORMAL；重复打卡返回 409/40900")
    public Result<AttendanceRecordView> clockOut(@AuthenticationPrincipal Jwt jwt) {
        return Result.ok(attendanceService.clockOut(currentUserId(jwt)));
    }

    @GetMapping("/records")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @Operation(summary = "分页查询考勤记录",
            description = "需要 business:attendance:manage，按数据范围过滤；month 缺省当前月，可按 userId、deptId、status、keyword（姓名/用户名/备注）筛选；按日期倒序")
    public Result<PageResult<AttendanceRecordView>> pageRecords(
            @RequestParam(required = false)
            @Parameter(description = "月份（yyyy-MM，缺省当前月）") String month,
            @RequestParam(required = false) @Positive(message = "用户 ID 必须大于 0") Long userId,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0") Long deptId,
            @RequestParam(required = false) @Size(max = 16, message = "考勤状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size) {
        return Result.ok(attendanceService.pageRecords(
                month, userId, deptId, status, keyword, page, size, currentScope()));
    }

    @PostMapping("/records")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @OperationLog(module = "考勤管理", operation = "补录考勤记录", type = OperationType.UPDATE)
    @Operation(summary = "补录/修正考勤记录",
            description = "按 userId + attendanceDate upsert；日期不能晚于今天；正常/迟到/早退必须填写上班时间；打卡时间须在考勤日期当天且下班晚于上班；覆盖已有打卡记录后来源为 MANUAL")
    public Result<AttendanceRecordView> saveRecord(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SaveAttendanceRecordRequest request) {
        AttendanceRecordCommand command = new AttendanceRecordCommand(
                request.userId(), request.attendanceDate(), request.status(),
                request.checkInTime(), request.checkOutTime(), request.remark());
        return Result.ok(attendanceService.saveManualRecord(command, currentUserId(jwt), currentScope()));
    }

    @GetMapping("/employees")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @Operation(summary = "查询数据范围内员工选项", description = "需要 business:attendance:manage；仅返回启用且所属部门启用的员工，最多 200 条，用于筛选与补录选择")
    public Result<List<AttendanceEmployee>> employees(
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(attendanceService.listEmployees(keyword, currentScope()));
    }

    @GetMapping("/stats/monthly")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @Operation(summary = "月度考勤汇总",
            description = "需要 business:attendance:manage，按数据范围与可选 deptId 汇总；应出勤工作日为周一至周五（当月截至今日），出勤率 = 出勤天数 / (员工数 × 应出勤工作日) × 100")
    public Result<AttendanceMonthlyStatsView> monthlyStats(
            @RequestParam(required = false)
            @Parameter(description = "月份（yyyy-MM，缺省当前月）") String month,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0") Long deptId) {
        return Result.ok(attendanceService.monthlyStats(month, deptId, currentScope()));
    }

    @GetMapping("/annual-leave/me")
    @PreAuthorize("hasAuthority('business:attendance:list')")
    @Operation(summary = "查询本人年度年假统计",
            description = "需要 business:attendance:list；返回年假总额/已休/审批中冻结/可用天数、申请状态计数、按申请起始月份归属的 12 个月使用天数与年假申请摘要；无 leave_balance 记录时展示默认额度并标记 initialized=false")
    public Result<AnnualLeaveMineView> myAnnualLeave(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @Min(value = 2000, message = "年份必须在 2000–2100 之间")
            @Max(value = 2100, message = "年份必须在 2000–2100 之间") Integer year) {
        return Result.ok(attendanceService.myAnnualLeave(year, currentUserId(jwt)));
    }

    @GetMapping("/annual-leave/stats")
    @PreAuthorize("hasAuthority('business:attendance:annual:stats')")
    @Operation(summary = "分页查询全员年假统计",
            description = "需要 business:attendance:annual:stats，按数据范围过滤；返回范围内汇总（员工数/已初始化数/总额/已休/冻结/可用/使用率）与员工分页；缺省额度取 oa.leave.annual-default-days")
    public Result<AnnualLeaveStatsView> annualLeaveStats(
            @RequestParam(required = false) @Min(value = 2000, message = "年份必须在 2000–2100 之间")
            @Max(value = 2100, message = "年份必须在 2000–2100 之间") Integer year,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0") Long deptId,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size) {
        return Result.ok(attendanceService.annualLeaveStats(year, deptId, keyword, page, size, currentScope()));
    }

    private AttendanceScope currentScope() {
        DataScopeContext context = dataScopeService.currentScope();
        return new AttendanceScope(context.scope(), context.userId(), context.deptIds());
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