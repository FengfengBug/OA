package com.oa.business.dashboard.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.oa.business.attendance.dto.AttendanceMonthlyStatsView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.business.attendance.dto.AttendanceSummary;
import com.oa.business.attendance.service.AttendanceService;
import com.oa.business.dashboard.config.DashboardConfiguration;
import com.oa.business.dashboard.dto.ApprovalMetricsSummary;
import com.oa.business.dashboard.dto.ApprovalMetricsView;
import com.oa.business.dashboard.dto.ApprovalProcessMetric;
import com.oa.business.dashboard.dto.AttendanceDailyMetric;
import com.oa.business.dashboard.dto.AttendanceDashboardView;
import com.oa.business.dashboard.dto.AttendanceStatusCount;
import com.oa.business.dashboard.dto.DashboardScope;
import com.oa.business.dashboard.dto.ExpenseDeptRankItem;
import com.oa.business.dashboard.dto.ExpenseRankingView;
import com.oa.business.dashboard.mapper.ApprovalProcessRow;
import com.oa.business.dashboard.mapper.ApprovalSummaryRow;
import com.oa.business.dashboard.mapper.AttendanceDailyRow;
import com.oa.business.dashboard.mapper.DashboardMetricsMapper;
import com.oa.business.dashboard.mapper.ExpenseDeptRankRow;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 数据看板聚合指标服务（Task8.1）。
 *
 * <p>提供三类只读指标：审批效率（平均审批耗时、通过率与按流程拆分）、部门报销排行、月度考勤看板。
 * 所有查询在当前用户数据范围内（本人/本部门/本部门及下级/全公司）过滤，并支持可选部门筛选；
 * 不新增表结构，全部基于既有 {@code wf_business_binding}、{@code biz_expense_apply} 与
 * {@code attendance_record} 聚合，月度汇总复用 {@link AttendanceService}。</p>
 */
@Service
public class DashboardMetricsService {

    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;
    private static final int DEFAULT_EXPENSE_LIMIT = 10;
    private static final int MIN_EXPENSE_LIMIT = 1;
    private static final int MAX_EXPENSE_LIMIT = 50;
    private static final BigDecimal ZERO_RATE = new BigDecimal("0.00");
    private static final BigDecimal ZERO_HOURS = new BigDecimal("0.00");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
    private static final DateTimeFormatter MONTH_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private final DashboardMetricsMapper mapper;
    private final AttendanceService attendanceService;
    private final Clock clock;

    public DashboardMetricsService(
            DashboardMetricsMapper mapper,
            AttendanceService attendanceService,
            @Qualifier(DashboardConfiguration.CLOCK_BEAN) Clock clock) {
        this.mapper = mapper;
        this.attendanceService = attendanceService;
        this.clock = clock;
    }

    // ---------------------------------------------------------------------
    // 审批效率指标
    // ---------------------------------------------------------------------

    /**
     * 审批效率指标：流程实例汇总与按流程定义拆分。
     *
     * @param from  流程启动日期下界（含，可空）
     * @param to    流程启动日期上界（含，可空）
     * @param deptId 发起人部门筛选（可空）
     * @param scope 当前用户数据范围
     */
    @Transactional(readOnly = true)
    public ApprovalMetricsView approvalMetrics(
            LocalDate from, LocalDate to, Long deptId, DashboardScope scope) {
        DateRange range = normalizeRange(from, to);
        Long deptFilter = validateDeptId(deptId);
        DashboardScope safeScope = scope == null ? DashboardScope.none() : scope;
        if (!safeScope.hasVisibleData()) {
            return new ApprovalMetricsView(from, to, deptFilter, emptySummary(), List.of());
        }
        ApprovalSummaryRow summaryRow = mapper.selectApprovalSummary(
                range.fromTime(), range.toTime(), deptFilter,
                safeScope.scope().name(), safeScope.userId(), safeScope.deptIds());
        List<ApprovalProcessRow> processRows = mapper.selectApprovalByProcess(
                range.fromTime(), range.toTime(), deptFilter,
                safeScope.scope().name(), safeScope.userId(), safeScope.deptIds());
        List<ApprovalProcessMetric> byProcess = (processRows == null ? List.<ApprovalProcessRow>of() : processRows)
                .stream()
                .map(this::toProcessMetric)
                .toList();
        return new ApprovalMetricsView(from, to, deptFilter, toSummary(summaryRow), byProcess);
    }

    // ---------------------------------------------------------------------
    // 部门报销排行
    // ---------------------------------------------------------------------

    /**
     * 部门报销排行：按申请总金额倒序，返回排行条目与未截断的部门数及总额。
     *
     * @param from   申请创建日期下界（含，可空）
     * @param to     申请创建日期上界（含，可空）
     * @param deptId 部门筛选（可空）
     * @param limit  排行条数上限（1–50，缺省 10）
     * @param scope  当前用户数据范围
     */
    @Transactional(readOnly = true)
    public ExpenseRankingView expenseRanking(
            LocalDate from, LocalDate to, Long deptId, Integer limit, DashboardScope scope) {
        DateRange range = normalizeRange(from, to);
        Long deptFilter = validateDeptId(deptId);
        int safeLimit = validateLimit(limit);
        DashboardScope safeScope = scope == null ? DashboardScope.none() : scope;
        if (!safeScope.hasVisibleData()) {
            return new ExpenseRankingView(from, to, deptFilter, safeLimit, 0,
                    ZERO_RATE, ZERO_RATE, List.of());
        }
        List<ExpenseDeptRankRow> rows = mapper.selectExpenseDeptRanking(
                range.fromTime(), range.toTime(), deptFilter,
                safeScope.scope().name(), safeScope.userId(), safeScope.deptIds());
        List<ExpenseDeptRankRow> safeRows = rows == null ? List.of() : rows;
        BigDecimal grandTotal = ZERO_RATE;
        BigDecimal grandApproved = ZERO_RATE;
        for (ExpenseDeptRankRow row : safeRows) {
            grandTotal = grandTotal.add(row.totalAmount());
            grandApproved = grandApproved.add(row.approvedAmount());
        }
        List<ExpenseDeptRankItem> records = new ArrayList<>();
        int count = Math.min(safeLimit, safeRows.size());
        for (int i = 0; i < count; i++) {
            ExpenseDeptRankRow row = safeRows.get(i);
            records.add(new ExpenseDeptRankItem(
                    i + 1, row.deptId(), row.deptName(), row.applyCount(), row.approvedCount(),
                    row.runningCount(), row.rejectedCount(), row.withdrawnCount(),
                    money(row.totalAmount()), money(row.approvedAmount())));
        }
        return new ExpenseRankingView(from, to, deptFilter, safeLimit, safeRows.size(),
                money(grandTotal), money(grandApproved), records);
    }

    // ---------------------------------------------------------------------
    // 月度考勤看板
    // ---------------------------------------------------------------------

    /**
     * 月度考勤看板：复用考勤月度汇总口径，补充 8 状态分布与全月每日统计。
     *
     * @param month  月份（yyyy-MM，缺省当前月）
     * @param deptId 部门筛选（可空）
     * @param scope  当前用户数据范围
     */
    @Transactional(readOnly = true)
    public AttendanceDashboardView attendanceMonthly(String month, Long deptId, DashboardScope scope) {
        YearMonth ym = parseMonth(month);
        Long deptFilter = validateDeptId(deptId);
        DashboardScope safeScope = scope == null ? DashboardScope.none() : scope;
        String normalizedMonth = ym.format(MONTH_FORMAT);
        AttendanceScope attendanceScope = new AttendanceScope(
                safeScope.scope(), safeScope.userId(), safeScope.deptIds());
        AttendanceMonthlyStatsView stats = attendanceService.monthlyStats(normalizedMonth, deptFilter, attendanceScope);
        AttendanceSummary summary = stats.summary();
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        List<AttendanceDailyMetric> daily;
        if (!safeScope.hasVisibleData()) {
            daily = emptyDaily(start, end);
        } else {
            List<AttendanceDailyRow> rows = mapper.selectAttendanceDaily(
                    start, ym.plusMonths(1).atDay(1), deptFilter,
                    safeScope.scope().name(), safeScope.userId(), safeScope.deptIds());
            daily = buildDaily(start, end, rows == null ? List.of() : rows);
        }
        return new AttendanceDashboardView(
                normalizedMonth, start, end, deptFilter, summary,
                statusDistribution(summary), daily);
    }

    // ---------------------------------------------------------------------
    // 聚合与口径换算
    // ---------------------------------------------------------------------

    private ApprovalMetricsSummary toSummary(ApprovalSummaryRow row) {
        if (row == null) {
            return emptySummary();
        }
        long approved = row.approvedInstances();
        long rejected = row.rejectedInstances();
        long decided = approved + rejected;
        long sumSeconds = Math.max(0L, row.sumDurationSeconds());
        return new ApprovalMetricsSummary(
                row.totalInstances(), row.runningInstances(), approved, rejected, row.withdrawnInstances(),
                decided, passRate(approved, decided), avgSeconds(sumSeconds, decided), avgHours(sumSeconds, decided));
    }

    private ApprovalProcessMetric toProcessMetric(ApprovalProcessRow row) {
        long approved = row.approvedInstances();
        long rejected = row.rejectedInstances();
        long decided = approved + rejected;
        long sumSeconds = Math.max(0L, row.sumDurationSeconds());
        return new ApprovalProcessMetric(
                row.processDefinitionKey(), row.totalInstances(), row.runningInstances(),
                approved, rejected, row.withdrawnInstances(), decided,
                passRate(approved, decided), avgSeconds(sumSeconds, decided), avgHours(sumSeconds, decided));
    }

    private static ApprovalMetricsSummary emptySummary() {
        return new ApprovalMetricsSummary(0L, 0L, 0L, 0L, 0L, 0L, ZERO_RATE, 0L, ZERO_HOURS);
    }

    private static BigDecimal passRate(long approved, long decided) {
        if (decided <= 0L) {
            return ZERO_RATE;
        }
        return BigDecimal.valueOf(approved).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(decided), 2, RoundingMode.HALF_UP);
    }

    private static long avgSeconds(long sumSeconds, long decided) {
        if (decided <= 0L) {
            return 0L;
        }
        return BigDecimal.valueOf(sumSeconds)
                .divide(BigDecimal.valueOf(decided), 0, RoundingMode.HALF_UP)
                .longValue();
    }

    private static BigDecimal avgHours(long sumSeconds, long decided) {
        if (decided <= 0L) {
            return ZERO_HOURS;
        }
        BigDecimal totalSeconds = BigDecimal.valueOf(sumSeconds);
        BigDecimal divisor = BigDecimal.valueOf(decided).multiply(SECONDS_PER_HOUR);
        return totalSeconds.divide(divisor, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
    }

    private static List<AttendanceStatusCount> statusDistribution(AttendanceSummary summary) {
        return List.of(
                new AttendanceStatusCount("NORMAL", "正常", summary.normalDays()),
                new AttendanceStatusCount("LATE", "迟到", summary.lateDays()),
                new AttendanceStatusCount("EARLY_LEAVE", "早退", summary.earlyLeaveDays()),
                new AttendanceStatusCount("ABSENT", "缺勤", summary.absentDays()),
                new AttendanceStatusCount("LEAVE", "请假", summary.leaveDays()),
                new AttendanceStatusCount("BUSINESS_TRIP", "出差", summary.businessTripDays()),
                new AttendanceStatusCount("FIELD", "外勤", summary.fieldDays()),
                new AttendanceStatusCount("REST", "休息", summary.restDays()));
    }

    private static List<AttendanceDailyMetric> buildDaily(
            LocalDate start, LocalDate end, List<AttendanceDailyRow> rows) {
        Map<LocalDate, AttendanceDailyRow> byDate = rows.stream()
                .filter(row -> row != null && row.attendanceDate() != null)
                .collect(Collectors.toMap(
                        AttendanceDailyRow::attendanceDate, Function.identity(), (first, second) -> first));
        List<AttendanceDailyMetric> daily = new ArrayList<>();
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            AttendanceDailyRow row = byDate.get(date);
            if (row == null) {
                daily.add(new AttendanceDailyMetric(date, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L));
            } else {
                daily.add(new AttendanceDailyMetric(
                        date, row.recordDays(), row.normalDays(), row.lateDays(), row.earlyLeaveDays(),
                        row.absentDays(), row.leaveDays(), row.businessTripDays(), row.fieldDays(), row.restDays()));
            }
        }
        return daily;
    }

    private static List<AttendanceDailyMetric> emptyDaily(LocalDate start, LocalDate end) {
        return buildDaily(start, end, List.of());
    }

    // ---------------------------------------------------------------------
    // 参数校验
    // ---------------------------------------------------------------------

    private static DateRange normalizeRange(LocalDate from, LocalDate to) {
        validateDate(from);
        validateDate(to);
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        LocalDateTime fromTime = from == null ? null : from.atStartOfDay();
        LocalDateTime toTime = to == null ? null : to.plusDays(1).atStartOfDay();
        return new DateRange(fromTime, toTime);
    }

    private static void validateDate(LocalDate date) {
        if (date != null && (date.getYear() < MIN_YEAR || date.getYear() > MAX_YEAR)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "日期超出允许范围");
        }
    }

    private static Long validateDeptId(Long deptId) {
        if (deptId != null && deptId <= 0L) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "部门ID无效");
        }
        return deptId;
    }

    private static int validateLimit(Integer limit) {
        int value = limit == null ? DEFAULT_EXPENSE_LIMIT : limit;
        if (value < MIN_EXPENSE_LIMIT || value > MAX_EXPENSE_LIMIT) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排行条数必须在 1–50 之间");
        }
        return value;
    }

    private YearMonth parseMonth(String month) {
        if (month == null || month.isBlank()) {
            return YearMonth.now(clock);
        }
        try {
            YearMonth parsed = YearMonth.parse(month.trim(), MONTH_FORMAT);
            if (parsed.getYear() < MIN_YEAR || parsed.getYear() > MAX_YEAR) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "月份超出允许范围");
            }
            return parsed;
        } catch (DateTimeParseException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "月份格式应为 yyyy-MM");
        }
    }

    private record DateRange(LocalDateTime fromTime, LocalDateTime toTime) {
    }
}