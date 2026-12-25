package com.oa.boot.controller;

import java.time.LocalDate;

import com.oa.boot.datascope.DataScopeService;
import com.oa.business.dashboard.dto.ApprovalMetricsView;
import com.oa.business.dashboard.dto.AttendanceDashboardView;
import com.oa.business.dashboard.dto.DashboardScope;
import com.oa.business.dashboard.dto.ExpenseRankingView;
import com.oa.business.dashboard.service.DashboardMetricsService;
import com.oa.common.api.Result;
import com.oa.common.datascope.DataScopeContext;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据看板聚合指标接口（Task8.1）。
 *
 * <p>统一权限 {@code dashboard:metrics:view}；全部查询只读，并通过 {@link DataScopeService}
 * 按当前用户数据范围（本人/本部门/本部门及下级/全公司）过滤。支持可选 {@code deptId} 在可见范围内二次筛选。</p>
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@Validated
@Tag(name = "数据看板指标", description = "管理看板聚合指标：审批效率、部门报销排行、月度考勤")
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

    private final DashboardMetricsService dashboardMetricsService;

    private final DataScopeService dataScopeService;

    public DashboardController(
            DashboardMetricsService dashboardMetricsService,
            DataScopeService dataScopeService) {
        this.dashboardMetricsService = dashboardMetricsService;
        this.dataScopeService = dataScopeService;
    }

    @GetMapping("/approval-metrics")
    @PreAuthorize("hasAuthority('dashboard:metrics:view')")
    @Operation(summary = "查询审批效率指标",
            description = "需要 dashboard:metrics:view；按数据范围过滤流程实例（发起人/发起人部门快照）；"
                    + "from/to 按流程启动日期（yyyy-MM-dd，含首尾，缺省不限）；返回实例状态计数、"
                    + "通过率 = COMPLETED/(COMPLETED+REJECTED)×100%、已决实例（COMPLETED+REJECTED）平均审批耗时（秒与小时）及按流程定义 key 拆分")
    public Result<ApprovalMetricsView> approvalMetrics(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "流程启动开始日期（yyyy-MM-dd，含当日）") LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "流程启动结束日期（yyyy-MM-dd，含当日）") LocalDate to,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0")
            @Parameter(description = "发起人部门 ID（可选，在数据范围内二次筛选）") Long deptId) {
        return Result.ok(dashboardMetricsService.approvalMetrics(from, to, deptId, currentScope()));
    }

    @GetMapping("/expense-ranking")
    @PreAuthorize("hasAuthority('dashboard:metrics:view')")
    @Operation(summary = "查询部门报销排行",
            description = "需要 dashboard:metrics:view；按数据范围过滤未删除报销申请（申请人/申请快照部门）；"
                    + "from/to 按申请创建日期（yyyy-MM-dd，含首尾，缺省不限）；按申请总金额倒序，"
                    + "limit 缺省 10、范围 1–50；返回未截断部门总数与总金额/已通过金额以及前 limit 条部门排行")
    public Result<ExpenseRankingView> expenseRanking(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "申请创建开始日期（yyyy-MM-dd，含当日）") LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            @Parameter(description = "申请创建结束日期（yyyy-MM-dd，含当日）") LocalDate to,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0")
            @Parameter(description = "部门 ID（可选，在数据范围内二次筛选）") Long deptId,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "排行条数必须大于等于 1")
            @Max(value = 50, message = "排行条数不能超过 50")
            @Parameter(description = "返回排行条数上限（1–50，缺省 10）") int limit) {
        return Result.ok(dashboardMetricsService.expenseRanking(from, to, deptId, limit, currentScope()));
    }

    @GetMapping("/attendance-monthly")
    @PreAuthorize("hasAuthority('dashboard:metrics:view')")
    @Operation(summary = "查询月度考勤看板",
            description = "需要 dashboard:metrics:view；month 缺省当前月（yyyy-MM）；按数据范围过滤考勤记录；"
                    + "summary 复用考勤月度汇总口径（应出勤工作日、员工数、各状态天数、出勤率等），"
                    + "statusDistribution 固定输出 8 种状态计数，daily 按日期升序覆盖当月每一天（无记录日期为 0）")
    public Result<AttendanceDashboardView> attendanceMonthly(
            @RequestParam(required = false)
            @Parameter(description = "月份（yyyy-MM，缺省当前月）") String month,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0")
            @Parameter(description = "部门 ID（可选，在数据范围内二次筛选）") Long deptId) {
        return Result.ok(dashboardMetricsService.attendanceMonthly(month, deptId, currentScope()));
    }

    private DashboardScope currentScope() {
        DataScopeContext context = dataScopeService.currentScope();
        return new DashboardScope(context.scope(), context.userId(), context.deptIds());
    }
}