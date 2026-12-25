package com.oa.business.attendance.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.attendance.config.AttendanceConfiguration;
import com.oa.business.attendance.config.AttendanceProperties;
import com.oa.business.attendance.dto.AnnualLeaveApplicationItem;
import com.oa.business.attendance.dto.AnnualLeaveMineView;
import com.oa.business.attendance.dto.AnnualLeaveMonthUsage;
import com.oa.business.attendance.dto.AnnualLeaveStatRow;
import com.oa.business.attendance.dto.AnnualLeaveStatsSummary;
import com.oa.business.attendance.dto.AnnualLeaveStatsView;
import com.oa.business.attendance.dto.AttendanceEmployee;
import com.oa.business.attendance.dto.AttendanceMonthView;
import com.oa.business.attendance.dto.AttendanceMonthlyStatsView;
import com.oa.business.attendance.dto.AttendanceRecordCommand;
import com.oa.business.attendance.dto.AttendanceRecordView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.business.attendance.dto.AttendanceSummary;
import com.oa.business.attendance.entity.AttendanceRecord;
import com.oa.business.attendance.mapper.AnnualLeaveApplicationRow;
import com.oa.business.attendance.mapper.AnnualLeaveStatEntityRow;
import com.oa.business.attendance.mapper.AnnualLeaveSummaryEntityRow;
import com.oa.business.attendance.mapper.AttendanceEmployeeRow;
import com.oa.business.attendance.mapper.AttendanceRecordMapper;
import com.oa.business.attendance.mapper.AttendanceSummaryRow;
import com.oa.business.leave.config.LeaveProperties;
import com.oa.business.leave.entity.LeaveBalance;
import com.oa.business.leave.mapper.LeaveBalanceMapper;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.datascope.DataScopeType;
import com.oa.common.exception.BusinessException;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤与年假统计服务（Task7.3）。
 *
 * <p>考勤：员工上/下班打卡根据 {@code oa.attendance.work-start/work-end/grace} 自动计算迟到/早退分钟数与工时；
 * 管理员可按用户+日期补录或修正记录（唯一键 upsert）。月度汇总基于记录状态与应出勤工作日。
 * 年假统计：个人余额来自 {@code leave_balance}（未初始化时展示默认额度），月度使用按申请起始月份归属：
 * APPROVED 记 totalDays，CLOSED 记 totalDays - cancelledDays。</p>
 */
@Service
public class AttendanceService {

    public static final String STATUS_NORMAL = "NORMAL";
    public static final String STATUS_LATE = "LATE";
    public static final String STATUS_EARLY_LEAVE = "EARLY_LEAVE";
    public static final String STATUS_ABSENT = "ABSENT";
    public static final String STATUS_LEAVE = "LEAVE";
    public static final String STATUS_BUSINESS_TRIP = "BUSINESS_TRIP";
    public static final String STATUS_FIELD = "FIELD";
    public static final String STATUS_REST = "REST";
    public static final String SOURCE_CLOCK = "CLOCK";
    public static final String SOURCE_MANUAL = "MANUAL";
    public static final String LEAVE_STATUS_RUNNING = "RUNNING";
    public static final String LEAVE_STATUS_APPROVED = "APPROVED";
    public static final String LEAVE_STATUS_REJECTED = "REJECTED";
    public static final String LEAVE_STATUS_WITHDRAWN = "WITHDRAWN";
    public static final String LEAVE_STATUS_CLOSED = "CLOSED";

    private static final Set<String> VALID_STATUSES = Set.of(
            STATUS_NORMAL, STATUS_LATE, STATUS_EARLY_LEAVE, STATUS_ABSENT,
            STATUS_LEAVE, STATUS_BUSINESS_TRIP, STATUS_FIELD, STATUS_REST);
    private static final Set<String> TIME_REQUIRED_STATUSES = Set.of(
            STATUS_NORMAL, STATUS_LATE, STATUS_EARLY_LEAVE);
    private static final DateTimeFormatter MONTH_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    /** Excel 导出单次最大行数（Task7.4），超出提示缩小筛选范围。 */
    public static final int MAX_EXPORT_ROWS = 5000;

    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_KEYWORD_LENGTH = 64;
    private static final int MAX_REMARK_LENGTH = 200;

    private final AttendanceRecordMapper mapper;
    private final LeaveBalanceMapper leaveBalanceMapper;
    private final AttendanceProperties properties;
    private final LeaveProperties leaveProperties;
    private final Clock clock;

    public AttendanceService(
            AttendanceRecordMapper mapper,
            LeaveBalanceMapper leaveBalanceMapper,
            AttendanceProperties properties,
            LeaveProperties leaveProperties,
            @Qualifier(AttendanceConfiguration.CLOCK_BEAN) Clock clock) {
        this.mapper = mapper;
        this.leaveBalanceMapper = leaveBalanceMapper;
        this.properties = properties;
        this.leaveProperties = leaveProperties;
        this.clock = clock;
    }

    // ---------------------------------------------------------------------
    // 打卡与管理员补录
    // ---------------------------------------------------------------------

    @Transactional
    public AttendanceRecordView clockIn(Long operatorId) {
        AttendanceEmployeeRow operator = requireActiveOperator(operatorId);
        LocalDateTime now = now();
        LocalDate today = now.toLocalDate();
        if (mapper.selectByUserAndDate(operatorId, today) != null) {
            throw new BusinessException(ResultCode.CONFLICT, "今日已打卡上班");
        }
        TimeMetrics metrics = metrics(now, null);
        AttendanceRecord record = new AttendanceRecord();
        record.setUserId(operatorId);
        record.setUserName(operator.displayName());
        record.setDeptId(operator.getDeptId());
        record.setDeptName(operator.getDeptName());
        record.setAttendanceDate(today);
        record.setCheckInTime(now);
        record.setCheckOutTime(null);
        record.setStatus(metrics.lateMinutes() > 0 ? STATUS_LATE : STATUS_NORMAL);
        record.setSource(SOURCE_CLOCK);
        record.setLateMinutes(metrics.lateMinutes());
        record.setEarlyLeaveMinutes(0);
        record.setWorkMinutes(0);
        record.setRemark(null);
        record.setCreatedBy(operatorId);
        record.setUpdatedBy(operatorId);
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        try {
            mapper.insert(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "今日已打卡上班");
        }
        return toView(mapper.selectByUserAndDate(operatorId, today));
    }

    @Transactional
    public AttendanceRecordView clockOut(Long operatorId) {
        requireActiveOperator(operatorId);
        LocalDateTime now = now();
        LocalDate today = now.toLocalDate();
        AttendanceRecord existing = mapper.selectByUserAndDate(operatorId, today);
        if (existing == null || existing.getCheckInTime() == null) {
            throw new BusinessException(ResultCode.CONFLICT, "请先完成上班打卡");
        }
        if (existing.getCheckOutTime() != null) {
            throw new BusinessException(ResultCode.CONFLICT, "今日已打卡下班");
        }
        TimeMetrics metrics = metrics(existing.getCheckInTime(), now);
        String status = metrics.lateMinutes() > 0
                ? STATUS_LATE
                : (metrics.earlyLeaveMinutes() > 0 ? STATUS_EARLY_LEAVE : STATUS_NORMAL);
        int updated = mapper.updateCheckOut(operatorId, today, now, status,
                metrics.lateMinutes(), metrics.earlyLeaveMinutes(), metrics.workMinutes(), operatorId);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "今日已打卡下班");
        }
        return toView(mapper.selectByUserAndDate(operatorId, today));
    }

    @Transactional
    public AttendanceRecordView saveManualRecord(AttendanceRecordCommand command, Long operatorId, AttendanceScope scope) {
        AttendanceRecord record = buildManualRecord(command, operatorId, scope);
        mapper.upsertManualRecord(record);
        return toView(mapper.selectByUserAndDate(record.getUserId(), record.getAttendanceDate()));
    }

    /**
     * 仅校验补录/修正命令而不落库（Task7.4 Excel 导入 dry-run 预校验复用同一套业务规则）。
     */
    @Transactional(readOnly = true)
    public void validateManualRecord(AttendanceRecordCommand command, Long operatorId, AttendanceScope scope) {
        buildManualRecord(command, operatorId, scope);
    }

    private AttendanceRecord buildManualRecord(
            AttendanceRecordCommand command, Long operatorId, AttendanceScope scope) {
        requireActiveOperator(operatorId);
        if (command == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤记录内容不能为空");
        }
        if (command.userId() == null || command.userId() <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择员工");
        }
        AttendanceEmployeeRow target = mapper.selectActiveEmployee(command.userId());
        if (target == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "员工不存在或已停用");
        }
        if (!canManageEmployee(scope, target.getUserId(), target.getDeptId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作该员工的考勤记录");
        }
        LocalDate date = command.attendanceDate();
        if (date == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择考勤日期");
        }
        if (date.getYear() < MIN_YEAR || date.getYear() > MAX_YEAR) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤日期超出允许范围");
        }
        if (date.isAfter(today())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤日期不能晚于今天");
        }
        String status = normalizeStatus(command.status());
        String remark = trimToNull(command.remark());
        if (remark != null && remark.length() > MAX_REMARK_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "备注不能超过 200 个字符");
        }
        LocalDateTime checkIn = trimSeconds(command.checkInTime());
        LocalDateTime checkOut = trimSeconds(command.checkOutTime());
        if (checkIn != null && !checkIn.toLocalDate().equals(date)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "上班时间必须属于考勤日期当天");
        }
        if (checkOut != null && !checkOut.toLocalDate().equals(date)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "下班时间必须属于考勤日期当天");
        }
        if (checkIn != null && checkOut != null && !checkOut.isAfter(checkIn)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "下班时间必须晚于上班时间");
        }
        if (TIME_REQUIRED_STATUSES.contains(status) && checkIn == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "正常/迟到/早退状态必须填写上班时间");
        }
        TimeMetrics metrics = metrics(checkIn, checkOut);
        LocalDateTime now = now();
        AttendanceRecord record = new AttendanceRecord();
        record.setUserId(target.getUserId());
        record.setUserName(target.displayName());
        record.setDeptId(target.getDeptId());
        record.setDeptName(target.getDeptName());
        record.setAttendanceDate(date);
        record.setCheckInTime(checkIn);
        record.setCheckOutTime(checkOut);
        record.setStatus(status);
        record.setSource(SOURCE_MANUAL);
        record.setLateMinutes(metrics.lateMinutes());
        record.setEarlyLeaveMinutes(metrics.earlyLeaveMinutes());
        record.setWorkMinutes(metrics.workMinutes());
        record.setRemark(remark);
        record.setCreatedBy(operatorId);
        record.setUpdatedBy(operatorId);
        record.setCreatedAt(now);
        record.setUpdatedAt(now);
        return record;
    }

    // ---------------------------------------------------------------------
    // 个人月度视图与管理端列表/汇总
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AttendanceMonthView myMonth(String month, Long operatorId) {
        AttendanceEmployeeRow operator = requireActiveOperator(operatorId);
        YearMonth ym = parseMonth(month);
        LocalDate start = ym.atDay(1);
        LocalDate next = ym.plusMonths(1).atDay(1);
        int required = requiredWorkdays(ym);
        List<AttendanceRecord> records = mapper.selectMonthRecordsForUser(operatorId, start, next);
        AttendanceSummary summary = buildSummary(mapper.selectSummaryForUser(operatorId, start, next), required, 1);
        AttendanceRecordView todayRecord = null;
        if (ym.equals(YearMonth.now(clock))) {
            LocalDate today = today();
            todayRecord = records.stream()
                    .filter(item -> today.equals(item.getAttendanceDate()))
                    .findFirst()
                    .map(AttendanceService::toView)
                    .orElse(null);
        }
        return new AttendanceMonthView(
                ym.format(MONTH_FORMAT),
                operator.getUserId(),
                operator.displayName(),
                operator.getDeptName(),
                summary,
                records.stream().map(AttendanceService::toView).toList(),
                todayRecord);
    }

    @Transactional(readOnly = true)
    public PageResult<AttendanceRecordView> pageRecords(
            String month,
            Long userId,
            Long deptId,
            String status,
            String keyword,
            int page,
            int size,
            AttendanceScope scope) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        YearMonth ym = parseMonth(month);
        Long userFilter = validatePositiveId(userId, "用户ID无效");
        Long deptFilter = validatePositiveId(deptId, "部门ID无效");
        String statusFilter = normalizeStatusFilter(status);
        String keywordFilter = normalizeKeyword(keyword);
        if (scope == null || !scope.hasVisibleData()) {
            return PageResult.of(0, safePage, safeSize, List.of());
        }
        LocalDate start = ym.atDay(1);
        LocalDate next = ym.plusMonths(1).atDay(1);
        Page<AttendanceRecord> p = mapper.selectRecordPage(new Page<>(safePage, safeSize), start, next,
                userFilter, statusFilter, keywordFilter,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter);
        List<AttendanceRecordView> records = p.getRecords().stream().map(AttendanceService::toView).toList();
        return PageResult.of(p.getTotal(), safePage, safeSize, records);
    }

    /**
     * 导出考勤记录（Task7.4）：与分页查询共用筛选与数据范围校验，不分页但上限 {@value #MAX_EXPORT_ROWS} 行。
     */
    @Transactional(readOnly = true)
    public List<AttendanceRecordView> exportRecords(
            String month, Long userId, Long deptId, String status, String keyword, AttendanceScope scope) {
        YearMonth ym = parseMonth(month);
        Long userFilter = validatePositiveId(userId, "用户ID无效");
        Long deptFilter = validatePositiveId(deptId, "部门ID无效");
        String statusFilter = normalizeStatusFilter(status);
        String keywordFilter = normalizeKeyword(keyword);
        if (scope == null || !scope.hasVisibleData()) {
            return List.of();
        }
        LocalDate start = ym.atDay(1);
        LocalDate next = ym.plusMonths(1).atDay(1);
        Page<AttendanceRecord> p = mapper.selectRecordPage(new Page<>(1, MAX_EXPORT_ROWS + 1, false), start, next,
                userFilter, statusFilter, keywordFilter,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter);
        if (p.getRecords().size() > MAX_EXPORT_ROWS) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "导出数据超过 " + MAX_EXPORT_ROWS + " 行，请缩小筛选范围后重试");
        }
        return p.getRecords().stream().map(AttendanceService::toView).toList();
    }

    @Transactional(readOnly = true)
    public AttendanceMonthlyStatsView monthlyStats(String month, Long deptId, AttendanceScope scope) {
        YearMonth ym = parseMonth(month);
        Long deptFilter = validatePositiveId(deptId, "部门ID无效");
        int required = requiredWorkdays(ym);
        if (scope == null || !scope.hasVisibleData()) {
            return new AttendanceMonthlyStatsView(ym.format(MONTH_FORMAT), required,
                    buildSummary(new AttendanceSummaryRow(), required, 0));
        }
        LocalDate start = ym.atDay(1);
        LocalDate next = ym.plusMonths(1).atDay(1);
        int employees = mapper.countScopedEmployees(
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter);
        AttendanceSummaryRow row = mapper.selectSummaryInScope(
                start, next, scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter);
        return new AttendanceMonthlyStatsView(ym.format(MONTH_FORMAT), required,
                buildSummary(row, required, employees));
    }

    @Transactional(readOnly = true)
    public List<AttendanceEmployee> listEmployees(String keyword, AttendanceScope scope) {
        String keywordFilter = normalizeKeyword(keyword);
        if (scope == null || !scope.hasVisibleData()) {
            return List.of();
        }
        return mapper.selectScopedEmployees(scope.scope().name(), scope.userId(), scope.deptIds(), null, keywordFilter)
                .stream()
                .map(row -> new AttendanceEmployee(
                        row.getUserId(), row.getUsername(), row.displayName(), row.getDeptId(), row.getDeptName()))
                .toList();
    }

    // ---------------------------------------------------------------------
    // 年假统计
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public AnnualLeaveMineView myAnnualLeave(Integer year, Long operatorId) {
        AttendanceEmployeeRow operator = requireActiveOperator(operatorId);
        int safeYear = validateYear(year);
        LocalDate yearStart = LocalDate.of(safeYear, 1, 1);
        LocalDate yearEnd = yearStart.plusYears(1);
        LeaveBalance balance = leaveBalanceMapper.selectByUserAndYear(operatorId, safeYear);
        boolean initialized = balance != null;
        BigDecimal totalDays;
        BigDecimal usedDays;
        BigDecimal frozenDays;
        if (initialized) {
            totalDays = scale1(balance.getTotalDays());
            usedDays = scale1(balance.getUsedDays());
            frozenDays = scale1(balance.getFrozenDays());
        } else {
            totalDays = scale1(leaveProperties.annualDefaultDays());
            usedDays = scale1(BigDecimal.ZERO);
            frozenDays = scale1(BigDecimal.ZERO);
        }
        BigDecimal availableDays = totalDays.subtract(usedDays).subtract(frozenDays).max(BigDecimal.ZERO).setScale(1, RoundingMode.UNNECESSARY);

        List<AnnualLeaveApplicationRow> rows = mapper.selectAnnualApplications(operatorId, yearStart, yearEnd);
        int approvedCount = 0;
        int runningCount = 0;
        int rejectedCount = 0;
        int withdrawnCount = 0;
        int closedCount = 0;
        BigDecimal[] monthly = new BigDecimal[13];
        for (int i = 1; i <= 12; i++) {
            monthly[i] = BigDecimal.ZERO.setScale(1, RoundingMode.UNNECESSARY);
        }
        List<AnnualLeaveApplicationItem> applications = new ArrayList<>(rows.size());
        for (AnnualLeaveApplicationRow row : rows) {
            switch (row.getStatus()) {
                case LEAVE_STATUS_APPROVED -> {
                    approvedCount++;
                    addMonthDays(monthly, row.getStartDate().getMonthValue(), scale1(row.getTotalDays()));
                }
                case LEAVE_STATUS_RUNNING -> runningCount++;
                case LEAVE_STATUS_REJECTED -> rejectedCount++;
                case LEAVE_STATUS_WITHDRAWN -> withdrawnCount++;
                case LEAVE_STATUS_CLOSED -> {
                    closedCount++;
                    BigDecimal effective = scale1(row.getTotalDays()).subtract(scale1(row.getCancelledDays()));
                    if (effective.signum() < 0) effective = BigDecimal.ZERO.setScale(1, RoundingMode.UNNECESSARY);
                    addMonthDays(monthly, row.getStartDate().getMonthValue(), effective);
                }
                default -> {
                    // 未知历史状态不计入统计
                }
            }
            applications.add(new AnnualLeaveApplicationItem(
                    row.getId(), row.getApplyNo(), row.getStartDate(), row.getEndDate(),
                    scale1(row.getTotalDays()), scale1(row.getCancelledDays()), row.getStatus(), row.getCreatedAt()));
        }
        List<AnnualLeaveMonthUsage> usage = new ArrayList<>(12);
        for (int i = 1; i <= 12; i++) {
            usage.add(new AnnualLeaveMonthUsage(i, monthly[i]));
        }
        return new AnnualLeaveMineView(
                operator.getUserId(), operator.displayName(), operator.getDeptName(), safeYear,
                totalDays, usedDays, frozenDays, availableDays, initialized,
                rows.size(), approvedCount, runningCount, rejectedCount, withdrawnCount, closedCount,
                usage, applications);
    }

    @Transactional(readOnly = true)
    public AnnualLeaveStatsView annualLeaveStats(
            Integer year, Long deptId, String keyword, int page, int size, AttendanceScope scope) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        int safeYear = validateYear(year);
        Long deptFilter = validatePositiveId(deptId, "部门ID无效");
        String keywordFilter = normalizeKeyword(keyword);
        BigDecimal defaultDays = scale1(leaveProperties.annualDefaultDays());
        if (scope == null || !scope.hasVisibleData()) {
            return new AnnualLeaveStatsView(safeYear, emptyAnnualSummary(), 0, safePage, safeSize, List.of());
        }
        LocalDate yearStart = LocalDate.of(safeYear, 1, 1);
        LocalDate yearEnd = yearStart.plusYears(1);
        AnnualLeaveSummaryEntityRow totals = mapper.selectAnnualLeaveStatsSummary(
                safeYear, yearStart, yearEnd, defaultDays,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter, keywordFilter);
        Page<AnnualLeaveStatEntityRow> p = mapper.selectAnnualLeaveStatsPage(
                new Page<>(safePage, safeSize), safeYear, yearStart, yearEnd, defaultDays,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter, keywordFilter);
        List<AnnualLeaveStatRow> rows = p.getRecords().stream()
                .map(row -> mapAnnualStatRow(row, safeYear))
                .toList();
        return new AnnualLeaveStatsView(safeYear, mapAnnualSummary(totals), p.getTotal(), safePage, safeSize, rows);
    }

    /**
     * 导出全员年假统计（Task7.4）：与分页统计共用筛选与数据范围，不分页但上限 {@value #MAX_EXPORT_ROWS} 行。
     */
    @Transactional(readOnly = true)
    public AnnualLeaveStatsView exportAnnualLeaveStats(
            Integer year, Long deptId, String keyword, AttendanceScope scope) {
        int safeYear = validateYear(year);
        Long deptFilter = validatePositiveId(deptId, "部门ID无效");
        String keywordFilter = normalizeKeyword(keyword);
        BigDecimal defaultDays = scale1(leaveProperties.annualDefaultDays());
        if (scope == null || !scope.hasVisibleData()) {
            return new AnnualLeaveStatsView(safeYear, emptyAnnualSummary(), 0, 1, 0, List.of());
        }
        LocalDate yearStart = LocalDate.of(safeYear, 1, 1);
        LocalDate yearEnd = yearStart.plusYears(1);
        AnnualLeaveSummaryEntityRow totals = mapper.selectAnnualLeaveStatsSummary(
                safeYear, yearStart, yearEnd, defaultDays,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter, keywordFilter);
        Page<AnnualLeaveStatEntityRow> p = mapper.selectAnnualLeaveStatsPage(
                new Page<>(1, MAX_EXPORT_ROWS + 1, false), safeYear, yearStart, yearEnd, defaultDays,
                scope.scope().name(), scope.userId(), scope.deptIds(), deptFilter, keywordFilter);
        if (p.getRecords().size() > MAX_EXPORT_ROWS) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "导出数据超过 " + MAX_EXPORT_ROWS + " 行，请缩小筛选范围后重试");
        }
        List<AnnualLeaveStatRow> rows = p.getRecords().stream()
                .map(row -> mapAnnualStatRow(row, safeYear))
                .toList();
        return new AnnualLeaveStatsView(safeYear, mapAnnualSummary(totals), rows.size(), 1, rows.size(), rows);
    }

    private AnnualLeaveStatRow mapAnnualStatRow(AnnualLeaveStatEntityRow row, int year) {
        return new AnnualLeaveStatRow(
                row.getUserId(), row.getUsername(), row.getRealName(), row.getDeptId(), row.getDeptName(),
                year,
                scale1(row.getTotalDays()), scale1(row.getUsedDays()), scale1(row.getFrozenDays()),
                scale1(row.getAvailableDays()),
                row.getInitialized() != null && row.getInitialized() == 1,
                intValue(row.getAnnualApplicationCount()), intValue(row.getRunningCount()),
                intValue(row.getApprovedCount()), intValue(row.getClosedCount()));
    }

    private AnnualLeaveStatsSummary mapAnnualSummary(AnnualLeaveSummaryEntityRow totals) {
        BigDecimal total = totals.totalDays().setScale(1, RoundingMode.HALF_UP);
        BigDecimal used = totals.usedDays().setScale(1, RoundingMode.HALF_UP);
        BigDecimal frozen = totals.frozenDays().setScale(1, RoundingMode.HALF_UP);
        BigDecimal available = totals.availableDays().setScale(1, RoundingMode.HALF_UP);
        return new AnnualLeaveStatsSummary(
                totals.employeeCount(), totals.initializedCount(),
                total, used, frozen, available, percent(used, total));
    }

    // ---------------------------------------------------------------------
    // 内部计算与校验
    // ---------------------------------------------------------------------

    /**
     * 校验目标员工是否位于当前操作人的数据范围内，防止越权补录/修正其他部门考勤。
     */
    private boolean canManageEmployee(AttendanceScope scope, Long targetUserId, Long targetDeptId) {
        if (scope == null || !scope.hasVisibleData() || targetUserId == null || targetDeptId == null) {
            return false;
        }
        return switch (scope.scope()) {
            case ALL -> true;
            case SELF -> scope.userId() != null && scope.userId().equals(targetUserId);
            case DEPT, DEPT_AND_CHILD -> scope.deptIds().contains(targetDeptId);
            case NONE -> false;
        };
    }

    private TimeMetrics metrics(LocalDateTime checkIn, LocalDateTime checkOut) {
        int late = 0;
        int early = 0;
        int work = 0;
        if (checkIn != null) {
            LocalDateTime lateThreshold = checkIn.toLocalDate()
                    .atTime(properties.workStart()).plusMinutes(properties.lateGraceMinutes());
            if (checkIn.isAfter(lateThreshold)) {
                late = ceilMinutes(Duration.between(lateThreshold, checkIn));
            }
        }
        if (checkOut != null) {
            LocalDateTime earlyThreshold = checkOut.toLocalDate()
                    .atTime(properties.workEnd()).minusMinutes(properties.earlyLeaveGraceMinutes());
            if (checkOut.isBefore(earlyThreshold)) {
                early = ceilMinutes(Duration.between(checkOut, earlyThreshold));
            }
        }
        if (checkIn != null && checkOut != null && checkOut.isAfter(checkIn)) {
            work = (int) Math.min(1440, Duration.between(checkIn, checkOut).toMinutes());
        }
        return new TimeMetrics(late, early, work);
    }

    private static int ceilMinutes(Duration duration) {
        long seconds = Math.max(0, duration.getSeconds());
        return (int) Math.min(1440, (seconds + 59) / 60);
    }

    private AttendanceSummary buildSummary(AttendanceSummaryRow row, int required, int employeeCount) {
        AttendanceSummaryRow safe = row == null ? new AttendanceSummaryRow() : row;
        int present = safe.normalDays() + safe.lateDays() + safe.earlyLeaveDays()
                + safe.businessTripDays() + safe.fieldDays();
        long expected = (long) Math.max(0, required) * Math.max(0, employeeCount);
        int missing = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, expected - safe.scheduledRecordedDays()));
        return new AttendanceSummary(
                required, employeeCount, expected, safe.recordDays(),
                safe.normalDays(), safe.lateDays(), safe.earlyLeaveDays(), safe.absentDays(),
                safe.leaveDays(), safe.businessTripDays(), safe.fieldDays(), safe.restDays(),
                present, missing, safe.lateOccurrences(), safe.earlyLeaveOccurrences(),
                safe.workMinutes(), percent(BigDecimal.valueOf(present), BigDecimal.valueOf(expected)));
    }

    private int requiredWorkdays(YearMonth month) {
        LocalDate today = today();
        LocalDate start = month.atDay(1);
        if (start.isAfter(today)) {
            return 0;
        }
        LocalDate end = month.atEndOfMonth();
        LocalDate cutoff = month.equals(YearMonth.from(today)) ? today : end;
        int count = 0;
        for (LocalDate cursor = start; !cursor.isAfter(cutoff); cursor = cursor.plusDays(1)) {
            DayOfWeek day = cursor.getDayOfWeek();
            if (day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY) {
                count++;
            }
        }
        return count;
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

    private int validateYear(Integer year) {
        int value = year == null ? YearMonth.now(clock).getYear() : year;
        if (value < MIN_YEAR || value > MAX_YEAR) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "年份必须在 2000–2100 之间");
        }
        return value;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择考勤状态");
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤状态无效");
        }
        return normalized;
    }

    private String normalizeStatusFilter(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        return normalizeStatus(status);
    }

    private String normalizeKeyword(String keyword) {
        String normalized = trimToNull(keyword);
        if (normalized != null && normalized.length() > MAX_KEYWORD_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关键字不能超过 64 个字符");
        }
        return normalized;
    }

    private Long validatePositiveId(Long value, String message) {
        if (value == null) return null;
        if (value <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, message);
        }
        return value;
    }

    private int validatePage(int page) {
        if (page < 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "页码必须大于等于 1");
        }
        return page;
    }

    private int validateSize(int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "每页条数必须在 1–100 之间");
        }
        return size;
    }

    private AttendanceEmployeeRow requireActiveOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "当前用户不可用");
        }
        AttendanceEmployeeRow operator = mapper.selectActiveEmployee(operatorId);
        if (operator == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "当前用户不可用");
        }
        return operator;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).withNano(0);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static LocalDateTime trimSeconds(LocalDateTime value) {
        return value == null ? null : value.withNano(0);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int intValue(Integer value) {
        return value == null ? 0 : value;
    }

    private static BigDecimal scale1(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.UNNECESSARY);
        }
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    private static void addMonthDays(BigDecimal[] monthly, int month, BigDecimal days) {
        if (month < 1 || month > 12) return;
        monthly[month] = monthly[month].add(days).setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal percent(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        return numerator.multiply(BigDecimal.valueOf(100))
                .divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private AnnualLeaveStatsSummary emptyAnnualSummary() {
        BigDecimal zero = BigDecimal.ZERO.setScale(1, RoundingMode.UNNECESSARY);
        return new AnnualLeaveStatsSummary(0, 0, zero, zero, zero, zero,
                BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY));
    }

    private static AttendanceRecordView toView(AttendanceRecord r) {
        if (r == null) return null;
        return new AttendanceRecordView(
                r.getId(), r.getUserId(), r.getUserName(), r.getDeptId(), r.getDeptName(),
                r.getAttendanceDate(), r.getCheckInTime(), r.getCheckOutTime(), r.getStatus(), r.getSource(),
                r.getLateMinutes() == null ? 0 : r.getLateMinutes(),
                r.getEarlyLeaveMinutes() == null ? 0 : r.getEarlyLeaveMinutes(),
                r.getWorkMinutes() == null ? 0 : r.getWorkMinutes(),
                r.getRemark(), r.getCreatedAt(), r.getUpdatedAt());
    }

    private record TimeMetrics(int lateMinutes, int earlyLeaveMinutes, int workMinutes) {
    }
}