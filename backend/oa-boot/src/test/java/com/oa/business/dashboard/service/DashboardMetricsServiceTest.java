package com.oa.business.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import com.oa.business.attendance.dto.AttendanceMonthlyStatsView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.business.attendance.dto.AttendanceSummary;
import com.oa.business.attendance.service.AttendanceService;
import com.oa.business.dashboard.dto.ApprovalMetricsSummary;
import com.oa.business.dashboard.dto.ApprovalMetricsView;
import com.oa.business.dashboard.dto.ApprovalProcessMetric;
import com.oa.business.dashboard.dto.AttendanceDailyMetric;
import com.oa.business.dashboard.dto.AttendanceDashboardView;
import com.oa.business.dashboard.dto.AttendanceStatusCount;
import com.oa.business.dashboard.dto.DashboardScope;
import com.oa.business.dashboard.dto.ExpenseRankingView;
import com.oa.business.dashboard.mapper.ApprovalProcessRow;
import com.oa.business.dashboard.mapper.ApprovalSummaryRow;
import com.oa.business.dashboard.mapper.AttendanceDailyRow;
import com.oa.business.dashboard.mapper.DashboardMetricsMapper;
import com.oa.business.dashboard.mapper.ExpenseDeptRankRow;
import com.oa.common.api.ResultCode;
import com.oa.common.datascope.DataScopeType;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 数据看板聚合指标服务单元测试（Task8.1）。
 */
class DashboardMetricsServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0, 0);
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DashboardScope ALL_SCOPE = DashboardScope.all();

    private DashboardMetricsMapper mapper;
    private AttendanceService attendanceService;
    private DashboardMetricsService service;

    @BeforeEach
    void setUp() {
        mapper = mock(DashboardMetricsMapper.class);
        attendanceService = mock(AttendanceService.class);
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        service = new DashboardMetricsService(mapper, attendanceService, clock);
    }

    @Test
    void approvalMetricsComputesPassRateDurationAndProcessBreakdown() {
        ApprovalSummaryRow summaryRow = summaryRow(6, 1, 3, 1, 1, 25_200L);
        when(mapper.selectApprovalSummary(
                LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 26, 0, 0),
                20L, "ALL", 99L, List.of()))
                .thenReturn(summaryRow);
        ApprovalProcessRow expense = processRow("expense_apply", 4, 1, 2, 0, 1, 18_000L);
        ApprovalProcessRow leave = processRow("leave_apply", 2, 0, 1, 1, 0, 7_200L);
        when(mapper.selectApprovalByProcess(
                LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 26, 0, 0),
                20L, "ALL", 99L, List.of()))
                .thenReturn(List.of(expense, leave));

        ApprovalMetricsView view = service.approvalMetrics(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 25), 20L,
                new DashboardScope(DataScopeType.ALL, 99L, List.of()));

        assertThat(view.from()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(view.to()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(view.deptId()).isEqualTo(20L);
        ApprovalMetricsSummary summary = view.summary();
        assertThat(summary.totalInstances()).isEqualTo(6L);
        assertThat(summary.runningInstances()).isEqualTo(1L);
        assertThat(summary.approvedInstances()).isEqualTo(3L);
        assertThat(summary.rejectedInstances()).isEqualTo(1L);
        assertThat(summary.withdrawnInstances()).isEqualTo(1L);
        assertThat(summary.decidedInstances()).isEqualTo(4L);
        assertThat(summary.approvalPassRate()).isEqualByComparingTo("75.00");
        // 25200 / 4 = 6300 秒 = 1.75 小时
        assertThat(summary.avgApprovalDurationSeconds()).isEqualTo(6300L);
        assertThat(summary.avgApprovalDurationHours()).isEqualByComparingTo("1.75");

        assertThat(view.byProcess()).hasSize(2);
        ApprovalProcessMetric first = view.byProcess().get(0);
        assertThat(first.processDefinitionKey()).isEqualTo("expense_apply");
        assertThat(first.totalInstances()).isEqualTo(4L);
        assertThat(first.decidedInstances()).isEqualTo(2L);
        assertThat(first.approvalPassRate()).isEqualByComparingTo("100.00");
        assertThat(first.avgApprovalDurationSeconds()).isEqualTo(9000L);
        assertThat(first.avgApprovalDurationHours()).isEqualByComparingTo("2.50");
        ApprovalProcessMetric second = view.byProcess().get(1);
        assertThat(second.processDefinitionKey()).isEqualTo("leave_apply");
        assertThat(second.approvalPassRate()).isEqualByComparingTo("50.00");
        assertThat(second.avgApprovalDurationSeconds()).isEqualTo(3600L);
        assertThat(second.avgApprovalDurationHours()).isEqualByComparingTo("1.00");
    }

    @Test
    void approvalMetricsWithoutDecidedInstancesReturnsZeroRateAndDuration() {
        when(mapper.selectApprovalSummary(
                isNull(), isNull(), isNull(), eq("ALL"), eq(99L), anyList()))
                .thenReturn(summaryRow(2, 1, 0, 0, 1, 0L));
        when(mapper.selectApprovalByProcess(
                isNull(), isNull(), isNull(), eq("ALL"), eq(99L), anyList()))
                .thenReturn(List.of(processRow("expense_apply", 2, 1, 0, 0, 1, 0L)));

        ApprovalMetricsView view = service.approvalMetrics(null, null, null,
                new DashboardScope(DataScopeType.ALL, 99L, List.of()));

        assertThat(view.from()).isNull();
        assertThat(view.to()).isNull();
        assertThat(view.summary().decidedInstances()).isZero();
        assertThat(view.summary().approvalPassRate()).isEqualByComparingTo("0.00");
        assertThat(view.summary().avgApprovalDurationSeconds()).isZero();
        assertThat(view.summary().avgApprovalDurationHours()).isEqualByComparingTo("0.00");
        assertThat(view.byProcess()).hasSize(1);
        assertThat(view.byProcess().get(0).approvalPassRate()).isEqualByComparingTo("0.00");
        assertThat(view.byProcess().get(0).avgApprovalDurationSeconds()).isZero();
    }

    @Test
    void noneScopeSkipsDashboardQueriesForAllMetrics() {
        DashboardScope none = DashboardScope.none();

        ApprovalMetricsView approval = service.approvalMetrics(null, null, null, none);
        assertThat(approval.summary()).isEqualTo(new ApprovalMetricsSummary(
                0L, 0L, 0L, 0L, 0L, 0L, new BigDecimal("0.00"), 0L, new BigDecimal("0.00")));
        assertThat(approval.byProcess()).isEmpty();

        ExpenseRankingView expense = service.expenseRanking(null, null, null, null, none);
        assertThat(expense.records()).isEmpty();
        assertThat(expense.limit()).isEqualTo(10);
        assertThat(expense.totalDepartments()).isZero();
        assertThat(expense.grandTotalAmount()).isEqualByComparingTo("0.00");
        assertThat(expense.grandApprovedAmount()).isEqualByComparingTo("0.00");

        when(attendanceService.monthlyStats(eq("2026-12"), isNull(), any(AttendanceScope.class)))
                .thenReturn(new AttendanceMonthlyStatsView("2026-12", 19, zeroAttendanceSummary(19)));
        AttendanceDashboardView attendance = service.attendanceMonthly(null, null, none);
        assertThat(attendance.month()).isEqualTo("2026-12");
        assertThat(attendance.daily()).hasSize(31);
        assertThat(attendance.daily()).allSatisfy(day -> {
            assertThat(day.recordDays()).isZero();
            assertThat(day.normalDays()).isZero();
        });
        verify(mapper, never()).selectApprovalSummary(any(), any(), any(), any(), any(), any());
        verify(mapper, never()).selectApprovalByProcess(any(), any(), any(), any(), any(), any());
        verify(mapper, never()).selectExpenseDeptRanking(any(), any(), any(), any(), any(), any());
        verify(mapper, never()).selectAttendanceDaily(any(), any(), any(), any(), any(), any());
    }

    @Test
    void approvalMetricsRejectsInvalidRangeAndDepartment() {
        assertBadRequest(() -> service.approvalMetrics(
                LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 25), null, ALL_SCOPE));
        assertBadRequest(() -> service.approvalMetrics(
                LocalDate.of(1999, 12, 1), null, null, ALL_SCOPE));
        assertBadRequest(() -> service.approvalMetrics(null, LocalDate.of(2101, 1, 1), null, ALL_SCOPE));
        assertBadRequest(() -> service.approvalMetrics(null, null, 0L, ALL_SCOPE));
        verify(mapper, never()).selectApprovalSummary(any(), any(), any(), any(), any(), any());
    }

    @Test
    void expenseRankingRanksLimitsAndKeepsGrandTotals() {
        ExpenseDeptRankRow first = rankRow(10L, "研发部", 4, 1, 1, 1, 1,
                "800.00", "0.00");
        ExpenseDeptRankRow second = rankRow(20L, "市场部", 2, 2, 0, 0, 0,
                "500.50", "300.00");
        ExpenseDeptRankRow third = rankRow(30L, "财务部", 1, 1, 0, 0, 0,
                "100.00", "100.00");
        when(mapper.selectExpenseDeptRanking(
                LocalDateTime.of(2026, 12, 1, 0, 0), LocalDateTime.of(2026, 12, 26, 0, 0),
                null, "ALL", 99L, List.of()))
                .thenReturn(List.of(first, second, third));

        ExpenseRankingView view = service.expenseRanking(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 25), null, 2,
                new DashboardScope(DataScopeType.ALL, 99L, List.of()));

        assertThat(view.limit()).isEqualTo(2);
        assertThat(view.totalDepartments()).isEqualTo(3);
        assertThat(view.grandTotalAmount()).isEqualByComparingTo("1400.50");
        assertThat(view.grandApprovedAmount()).isEqualByComparingTo("400.00");
        assertThat(view.records()).hasSize(2);
        assertThat(view.records().get(0).rank()).isEqualTo(1);
        assertThat(view.records().get(0).deptId()).isEqualTo(10L);
        assertThat(view.records().get(0).deptName()).isEqualTo("研发部");
        assertThat(view.records().get(0).applyCount()).isEqualTo(4L);
        assertThat(view.records().get(0).approvedCount()).isEqualTo(1L);
        assertThat(view.records().get(0).runningCount()).isEqualTo(1L);
        assertThat(view.records().get(0).rejectedCount()).isEqualTo(1L);
        assertThat(view.records().get(0).withdrawnCount()).isEqualTo(1L);
        assertThat(view.records().get(0).totalAmount()).isEqualByComparingTo("800.00");
        assertThat(view.records().get(0).approvedAmount()).isEqualByComparingTo("0.00");
        assertThat(view.records().get(1).rank()).isEqualTo(2);
        assertThat(view.records().get(1).deptId()).isEqualTo(20L);
        assertThat(view.records().get(1).approvedAmount()).isEqualByComparingTo("300.00");
    }

    @Test
    void expenseRankingHandlesEmptyRowsAndRejectsInvalidLimit() {
        when(mapper.selectExpenseDeptRanking(isNull(), isNull(), eq(30L), eq("SELF"), eq(7L), eq(List.of())))
                .thenReturn(List.of());
        ExpenseRankingView empty = service.expenseRanking(null, null, 30L, null,
                new DashboardScope(DataScopeType.SELF, 7L, List.of()));
        assertThat(empty.limit()).isEqualTo(10);
        assertThat(empty.totalDepartments()).isZero();
        assertThat(empty.grandTotalAmount()).isEqualByComparingTo("0.00");
        assertThat(empty.grandApprovedAmount()).isEqualByComparingTo("0.00");
        assertThat(empty.records()).isEmpty();

        assertBadRequest(() -> service.expenseRanking(null, null, null, 0, ALL_SCOPE));
        assertBadRequest(() -> service.expenseRanking(null, null, null, 51, ALL_SCOPE));
        assertBadRequest(() -> service.expenseRanking(
                LocalDate.of(2026, 12, 26), LocalDate.of(2026, 12, 25), null, 10, ALL_SCOPE));
        assertBadRequest(() -> service.expenseRanking(null, null, -1L, 10, ALL_SCOPE));
    }

    @Test
    void attendanceMonthlyFillsEveryDayAndBuildsFixedStatusDistribution() {
        AttendanceSummary summary = new AttendanceSummary(
                20, 3, 60, 9, 3, 1, 0, 1, 1, 1, 0, 2, 5, 55, 1, 0, 480,
                new BigDecimal("8.33"));
        when(attendanceService.monthlyStats(
                eq("2026-02"), eq(10L), eq(new AttendanceScope(DataScopeType.DEPT, 7L, List.of(10L, 11L)))))
                .thenReturn(new AttendanceMonthlyStatsView("2026-02", 20, summary));
        AttendanceDailyRow feb2 = dailyRow(LocalDate.of(2026, 2, 2), 3, 2, 1, 0, 0, 0, 0, 0, 0);
        AttendanceDailyRow feb3 = dailyRow(LocalDate.of(2026, 2, 3), 2, 0, 0, 0, 0, 0, 0, 0, 2);
        when(mapper.selectAttendanceDaily(
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 3, 1), 10L,
                "DEPT", 7L, List.of(10L, 11L)))
                .thenReturn(List.of(feb2, feb3));

        AttendanceDashboardView view = service.attendanceMonthly(
                "2026-02", 10L, new DashboardScope(DataScopeType.DEPT, 7L, List.of(10L, 11L)));

        assertThat(view.month()).isEqualTo("2026-02");
        assertThat(view.from()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(view.to()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(view.deptId()).isEqualTo(10L);
        assertThat(view.summary()).isEqualTo(summary);

        assertThat(view.statusDistribution()).hasSize(8);
        assertThat(view.statusDistribution()).extracting(AttendanceStatusCount::status)
                .containsExactly("NORMAL", "LATE", "EARLY_LEAVE", "ABSENT",
                        "LEAVE", "BUSINESS_TRIP", "FIELD", "REST");
        assertThat(view.statusDistribution()).extracting(AttendanceStatusCount::label)
                .containsExactly("正常", "迟到", "早退", "缺勤", "请假", "出差", "外勤", "休息");
        assertThat(view.statusDistribution()).extracting(AttendanceStatusCount::count)
                .containsExactly(3L, 1L, 0L, 1L, 1L, 1L, 0L, 2L);

        assertThat(view.daily()).hasSize(28);
        assertThat(view.daily().get(0).date()).isEqualTo(LocalDate.of(2026, 2, 1));
        assertThat(view.daily().get(0).recordDays()).isZero();
        AttendanceDailyMetric day2 = view.daily().get(1);
        assertThat(day2.date()).isEqualTo(LocalDate.of(2026, 2, 2));
        assertThat(day2.recordDays()).isEqualTo(3L);
        assertThat(day2.normalDays()).isEqualTo(2L);
        assertThat(day2.lateDays()).isEqualTo(1L);
        AttendanceDailyMetric day3 = view.daily().get(2);
        assertThat(day3.date()).isEqualTo(LocalDate.of(2026, 2, 3));
        assertThat(day3.restDays()).isEqualTo(2L);
        assertThat(view.daily().get(27).date()).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(view.daily().get(27).recordDays()).isZero();
    }

    @Test
    void attendanceMonthlyDefaultsMonthToClockAndValidatesInputs() {
        AttendanceSummary summary = zeroAttendanceSummary(19);
        when(attendanceService.monthlyStats(eq("2026-12"), isNull(), any(AttendanceScope.class)))
                .thenReturn(new AttendanceMonthlyStatsView("2026-12", 19, summary));
        when(mapper.selectAttendanceDaily(
                LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1), null,
                "ALL", 99L, List.of()))
                .thenReturn(List.of(dailyRow(LocalDate.of(2026, 12, 25), 1, 1, 0, 0, 0, 0, 0, 0, 0)));

        AttendanceDashboardView view = service.attendanceMonthly(
                "  ", null, new DashboardScope(DataScopeType.ALL, 99L, List.of()));

        assertThat(view.month()).isEqualTo("2026-12");
        assertThat(view.from()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(view.to()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(view.daily()).hasSize(31);
        assertThat(view.daily().get(24).date()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(view.daily().get(24).normalDays()).isEqualTo(1L);

        assertBadRequest(() -> service.attendanceMonthly("2026-13", null, ALL_SCOPE));
        assertBadRequest(() -> service.attendanceMonthly("2026-1", null, ALL_SCOPE));
        assertBadRequest(() -> service.attendanceMonthly("1999-12", null, ALL_SCOPE));
        assertBadRequest(() -> service.attendanceMonthly("2026-12", 0L, ALL_SCOPE));
        verify(attendanceService, never()).monthlyStats(eq("2026-13"), any(), any());
    }

    // ---------------------------------------------------------------------
    // 构造辅助
    // ---------------------------------------------------------------------

    private static ApprovalSummaryRow summaryRow(
            long total, long running, long approved, long rejected, long withdrawn, long sumSeconds) {
        ApprovalSummaryRow row = new ApprovalSummaryRow();
        row.setTotalInstances(total);
        row.setRunningInstances(running);
        row.setApprovedInstances(approved);
        row.setRejectedInstances(rejected);
        row.setWithdrawnInstances(withdrawn);
        row.setSumDurationSeconds(sumSeconds);
        return row;
    }

    private static ApprovalProcessRow processRow(
            String key, long total, long running, long approved, long rejected,
            long withdrawn, long sumSeconds) {
        ApprovalProcessRow row = new ApprovalProcessRow();
        row.setProcessDefinitionKey(key);
        row.setTotalInstances(total);
        row.setRunningInstances(running);
        row.setApprovedInstances(approved);
        row.setRejectedInstances(rejected);
        row.setWithdrawnInstances(withdrawn);
        row.setSumDurationSeconds(sumSeconds);
        return row;
    }

    private static ExpenseDeptRankRow rankRow(
            Long deptId, String deptName, long apply, long approved, long running,
            long rejected, long withdrawn, String totalAmount, String approvedAmount) {
        ExpenseDeptRankRow row = new ExpenseDeptRankRow();
        row.setDeptId(deptId);
        row.setDeptName(deptName);
        row.setApplyCount(apply);
        row.setApprovedCount(approved);
        row.setRunningCount(running);
        row.setRejectedCount(rejected);
        row.setWithdrawnCount(withdrawn);
        row.setTotalAmount(new BigDecimal(totalAmount));
        row.setApprovedAmount(new BigDecimal(approvedAmount));
        return row;
    }

    private static AttendanceDailyRow dailyRow(
            LocalDate date, long record, long normal, long late, long earlyLeave,
            long absent, long leave, long trip, long field, long rest) {
        AttendanceDailyRow row = new AttendanceDailyRow();
        row.setAttendanceDate(date);
        row.setRecordDays(record);
        row.setNormalDays(normal);
        row.setLateDays(late);
        row.setEarlyLeaveDays(earlyLeave);
        row.setAbsentDays(absent);
        row.setLeaveDays(leave);
        row.setBusinessTripDays(trip);
        row.setFieldDays(field);
        row.setRestDays(rest);
        return row;
    }

    private static AttendanceSummary zeroAttendanceSummary(int requiredWorkdays) {
        return new AttendanceSummary(
                requiredWorkdays, 0, 0L, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
                0, 0, 0L, new BigDecimal("0.00"));
    }

    private static void assertBadRequest(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode())
                        .isEqualTo(ResultCode.BAD_REQUEST));
    }
}