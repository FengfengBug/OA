package com.oa.business.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.attendance.config.AttendanceProperties;
import com.oa.business.attendance.dto.AnnualLeaveMineView;
import com.oa.business.attendance.dto.AnnualLeaveStatsView;
import com.oa.business.attendance.dto.AttendanceMonthView;
import com.oa.business.attendance.dto.AttendanceMonthlyStatsView;
import com.oa.business.attendance.dto.AttendanceRecordCommand;
import com.oa.business.attendance.dto.AttendanceRecordView;
import com.oa.business.attendance.dto.AttendanceScope;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

/**
 * 考勤与年假统计单元测试（Task7.3）。
 */
class AttendanceServiceTest {

    private static final long OPERATOR_ID = 1L;
    private static final long TARGET_ID = 2L;
    private static final AttendanceScope ALL_SCOPE = new AttendanceScope(DataScopeType.ALL, OPERATOR_ID, List.of());
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 5);

    private AttendanceRecordMapper mapper;
    private LeaveBalanceMapper balanceMapper;
    private AttendanceService service;
    private AttendanceService morningService;
    private final AttendanceProperties properties = AttendanceProperties.defaults();
    private final LeaveProperties leaveProperties = new LeaveProperties(null, null, null, null, null, null, null);

    @BeforeEach
    void setUp() {
        mapper = mock(AttendanceRecordMapper.class);
        balanceMapper = mock(LeaveBalanceMapper.class);
        service = new AttendanceService(mapper, balanceMapper, properties, leaveProperties, fixedClock(NOW));
        morningService = new AttendanceService(mapper, balanceMapper, properties, leaveProperties,
                fixedClock(LocalDateTime.of(2026, 12, 25, 8, 55)));
    }

    @Test
    void clockInMarksLateWhenAfterWorkStart() {
        AttendanceEmployeeRow operator = employee(OPERATOR_ID, "谢雨峰");
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(operator);
        AtomicReference<AttendanceRecord> saved = new AtomicReference<>();
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(null).thenAnswer(inv -> saved.get());
        when(mapper.insert(any(AttendanceRecord.class))).thenAnswer(inv -> {
            AttendanceRecord record = inv.getArgument(0);
            record.setId(100L);
            saved.set(record);
            return 1;
        });

        AttendanceRecordView view = service.clockIn(OPERATOR_ID);

        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(mapper).insert(captor.capture());
        AttendanceRecord record = captor.getValue();
        assertThat(record.getUserId()).isEqualTo(OPERATOR_ID);
        assertThat(record.getUserName()).isEqualTo("谢雨峰");
        assertThat(record.getStatus()).isEqualTo("LATE");
        assertThat(record.getLateMinutes()).isEqualTo(65);
        assertThat(record.getEarlyLeaveMinutes()).isZero();
        assertThat(record.getWorkMinutes()).isZero();
        assertThat(record.getSource()).isEqualTo("CLOCK");
        assertThat(record.getCheckInTime()).isEqualTo(NOW);
        assertThat(record.getCreatedAt().getNano()).isZero();
        assertThat(view.id()).isEqualTo(100L);
        assertThat(view.lateMinutes()).isEqualTo(65);
    }

    @Test
    void clockInOnTimeIsNormalAndRejectsDuplicateOrRace() {
        AttendanceEmployeeRow operator = employee(OPERATOR_ID, "谢雨峰");
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(operator);
        LocalDate today = LocalDate.of(2026, 12, 25);
        LocalDateTime at = LocalDateTime.of(2026, 12, 25, 8, 55);
        AtomicReference<AttendanceRecord> saved = new AtomicReference<>();
        when(mapper.selectByUserAndDate(OPERATOR_ID, today)).thenReturn(null).thenAnswer(inv -> saved.get());
        when(mapper.insert(any(AttendanceRecord.class))).thenAnswer(inv -> {
            AttendanceRecord record = inv.getArgument(0);
            record.setId(101L);
            saved.set(record);
            return 1;
        });

        AttendanceRecordView view = morningService.clockIn(OPERATOR_ID);
        assertThat(view.status()).isEqualTo("NORMAL");
        assertThat(view.lateMinutes()).isZero();
        assertThat(view.checkInTime()).isEqualTo(at);

        when(mapper.selectByUserAndDate(OPERATOR_ID, today)).thenReturn(record(1L, today, "NORMAL"));
        assertCode(() -> service.clockIn(OPERATOR_ID), ResultCode.CONFLICT);

        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(null);
        when(mapper.insert(any(AttendanceRecord.class))).thenThrow(new DuplicateKeyException("dup"));
        assertCode(() -> service.clockIn(OPERATOR_ID), ResultCode.CONFLICT);
    }

    @Test
    void clockOutComputesEarlyLeaveAndWorkMinutes() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        AttendanceRecord existing = record(1L, TODAY, "NORMAL");
        existing.setCheckInTime(LocalDateTime.of(2026, 12, 25, 8, 55));
        AttendanceRecord after = record(1L, TODAY, "EARLY_LEAVE");
        after.setCheckInTime(existing.getCheckInTime());
        after.setCheckOutTime(LocalDateTime.of(2026, 12, 25, 17, 40));
        after.setEarlyLeaveMinutes(20);
        after.setWorkMinutes(525);
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(existing, after);
        when(mapper.updateCheckOut(eq(OPERATOR_ID), eq(TODAY), any(), eq("EARLY_LEAVE"), eq(0), eq(20), eq(525),
                eq(OPERATOR_ID))).thenReturn(1);
        AttendanceService eveningService = new AttendanceService(mapper, balanceMapper, properties, leaveProperties,
                fixedClock(LocalDateTime.of(2026, 12, 25, 17, 40)));

        AttendanceRecordView view = eveningService.clockOut(OPERATOR_ID);

        verify(mapper).updateCheckOut(eq(OPERATOR_ID), eq(TODAY), any(), eq("EARLY_LEAVE"), eq(0), eq(20), eq(525),
                eq(OPERATOR_ID));
        assertThat(view.status()).isEqualTo("EARLY_LEAVE");
        assertThat(view.earlyLeaveMinutes()).isEqualTo(20);
        assertThat(view.workMinutes()).isEqualTo(525);
    }

    @Test
    void clockOutKeepsLateStatusWhenAlsoEarly() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        AttendanceRecord existing = record(1L, TODAY, "LATE");
        existing.setCheckInTime(LocalDateTime.of(2026, 12, 25, 9, 15));
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(existing);
        when(mapper.updateCheckOut(eq(OPERATOR_ID), eq(TODAY), any(), eq("LATE"), eq(15), eq(25), eq(500),
                eq(OPERATOR_ID))).thenReturn(1);
        AttendanceService eveningService = new AttendanceService(mapper, balanceMapper, properties, leaveProperties,
                fixedClock(LocalDateTime.of(2026, 12, 25, 17, 35)));

        AttendanceRecordView view = eveningService.clockOut(OPERATOR_ID);

        assertThat(view.status()).isEqualTo("LATE");
    }

    @Test
    void clockOutRequiresCheckInAndRejectsDuplicate() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(null);
        assertCode(() -> service.clockOut(OPERATOR_ID), ResultCode.CONFLICT);

        AttendanceRecord existing = record(1L, TODAY, "NORMAL");
        existing.setCheckInTime(NOW.minusHours(1));
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(existing);
        assertCode(() -> service.clockOut(OPERATOR_ID), ResultCode.CONFLICT);

        existing.setCheckOutTime(NOW);
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(existing);
        assertCode(() -> service.clockOut(OPERATOR_ID), ResultCode.CONFLICT);

        existing.setCheckOutTime(null);
        when(mapper.selectByUserAndDate(OPERATOR_ID, TODAY)).thenReturn(existing);
        when(mapper.updateCheckOut(any(), any(), any(), any(), anyInt(), anyInt(), anyInt(), any()))
                .thenReturn(0);
        assertCode(() -> service.clockOut(OPERATOR_ID), ResultCode.CONFLICT);
    }

    @Test
    void saveManualRecordTrimsAndUpsertsWithComputedMetrics() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "管理员"));
        when(mapper.selectActiveEmployee(TARGET_ID)).thenReturn(employee(TARGET_ID, "员工乙"));
        AttendanceRecord result = record(9L, LocalDate.of(2026, 12, 3), "LATE");
        result.setUserId(TARGET_ID);
        result.setCheckInTime(LocalDateTime.of(2026, 12, 3, 9, 20));
        result.setCheckOutTime(LocalDateTime.of(2026, 12, 3, 18, 5));
        result.setLateMinutes(20);
        result.setWorkMinutes(525);
        when(mapper.selectByUserAndDate(TARGET_ID, LocalDate.of(2026, 12, 3))).thenReturn(result);

        AttendanceRecordView view = service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, LocalDate.of(2026, 12, 3), " late ",
                LocalDateTime.of(2026, 12, 3, 9, 20), LocalDateTime.of(2026, 12, 3, 18, 5),
                "  交通拥堵  "), OPERATOR_ID, ALL_SCOPE);

        ArgumentCaptor<AttendanceRecord> captor = ArgumentCaptor.forClass(AttendanceRecord.class);
        verify(mapper).upsertManualRecord(captor.capture());
        AttendanceRecord saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(TARGET_ID);
        assertThat(saved.getUserName()).isEqualTo("员工乙");
        assertThat(saved.getStatus()).isEqualTo("LATE");
        assertThat(saved.getSource()).isEqualTo("MANUAL");
        assertThat(saved.getLateMinutes()).isEqualTo(20);
        assertThat(saved.getEarlyLeaveMinutes()).isZero();
        assertThat(saved.getWorkMinutes()).isEqualTo(525);
        assertThat(saved.getRemark()).isEqualTo("交通拥堵");
        assertThat(saved.getCheckInTime()).isEqualTo(LocalDateTime.of(2026, 12, 3, 9, 20));
        assertThat(view.id()).isEqualTo(9L);
    }

    @Test
    void saveManualRecordValidatesFieldsAndTarget() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "管理员"));
        when(mapper.selectActiveEmployee(TARGET_ID)).thenReturn(employee(TARGET_ID, "员工乙"));
        LocalDate day = LocalDate.of(2026, 12, 3);

        assertCode(() -> service.saveManualRecord(null, OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                null, day, "NORMAL", day.atTime(9, 0), null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, null, "NORMAL", null, null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, LocalDate.of(2026, 12, 26), "NORMAL",
                LocalDateTime.of(2026, 12, 26, 9, 0), null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "UNKNOWN", day.atTime(9, 0), null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "NORMAL", null, null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "NORMAL", LocalDateTime.of(2026, 12, 4, 9, 0), null, null), OPERATOR_ID, ALL_SCOPE),
                ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "LATE", day.atTime(9, 20), day.atTime(9, 10), null), OPERATOR_ID, ALL_SCOPE),
                ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "LEAVE", null, null, "x".repeat(201)), OPERATOR_ID, ALL_SCOPE), ResultCode.BAD_REQUEST);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "LEAVE", null, null, null), 0L, ALL_SCOPE), ResultCode.UNAUTHORIZED);
        when(mapper.selectActiveEmployee(TARGET_ID)).thenReturn(null);
        assertCode(() -> service.saveManualRecord(new AttendanceRecordCommand(
                TARGET_ID, day, "LEAVE", null, null, null), OPERATOR_ID, ALL_SCOPE), ResultCode.NOT_FOUND);
        verify(mapper, never()).upsertManualRecord(any());
    }

    @Test
    void saveManualRecordRejectsTargetOutsideDataScope() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "管理员"));
        when(mapper.selectActiveEmployee(TARGET_ID)).thenReturn(employee(TARGET_ID, "员工乙"));
        LocalDate day = LocalDate.of(2026, 12, 3);
        AttendanceRecordCommand command = new AttendanceRecordCommand(
                TARGET_ID, day, "LEAVE", null, null, "年假");

        assertCode(() -> service.saveManualRecord(command, OPERATOR_ID,
                new AttendanceScope(DataScopeType.DEPT, OPERATOR_ID, List.of(20L))), ResultCode.FORBIDDEN);
        assertCode(() -> service.saveManualRecord(command, OPERATOR_ID,
                new AttendanceScope(DataScopeType.SELF, OPERATOR_ID, List.of())), ResultCode.FORBIDDEN);
        assertCode(() -> service.saveManualRecord(command, OPERATOR_ID,
                new AttendanceScope(DataScopeType.NONE, OPERATOR_ID, List.of())), ResultCode.FORBIDDEN);
        assertCode(() -> service.saveManualRecord(command, OPERATOR_ID, null), ResultCode.FORBIDDEN);
        verify(mapper, never()).upsertManualRecord(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void myMonthBuildsSummaryRecordsAndTodayRecord() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        AttendanceRecord earlier = record(1L, LocalDate.of(2026, 12, 1), "NORMAL");
        AttendanceRecord today = record(2L, TODAY, "LATE");
        when(mapper.selectMonthRecordsForUser(OPERATOR_ID, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(List.of(earlier, today));
        AttendanceSummaryRow row = summaryRow(1, 1, 0, 0, 0, 0, 0, 0, 2);
        when(mapper.selectSummaryForUser(OPERATOR_ID, LocalDate.of(2026, 12, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(row);

        AttendanceMonthView view = service.myMonth(null, OPERATOR_ID);

        assertThat(view.month()).isEqualTo("2026-12");
        assertThat(view.userName()).isEqualTo("谢雨峰");
        assertThat(view.records()).hasSize(2);
        assertThat(view.todayRecord().attendanceDate()).isEqualTo(TODAY);
        assertThat(view.summary().requiredWorkdays()).isEqualTo(19);
        assertThat(view.summary().employeeCount()).isEqualTo(1);
        assertThat(view.summary().totalExpectedDays()).isEqualTo(19);
        assertThat(view.summary().presentDays()).isEqualTo(2);
        assertThat(view.summary().missingDays()).isEqualTo(17);
        assertThat(view.summary().attendanceRate()).isEqualByComparingTo("10.53");

        assertCode(() -> service.myMonth("2026-13", OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> service.myMonth("2026/12", OPERATOR_ID), ResultCode.BAD_REQUEST);
    }

    @Test
    void monthlyStatsComputesExpectedDaysForScopesAndPeriods() {
        AttendanceScope all = new AttendanceScope(DataScopeType.ALL, OPERATOR_ID, List.of());
        when(mapper.countScopedEmployees("ALL", OPERATOR_ID, List.of(), null)).thenReturn(2);
        when(mapper.selectSummaryInScope(
                LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1), "ALL", OPERATOR_ID, List.of(), null))
                .thenReturn(summaryRow(2, 1, 0, 1, 1, 0, 0, 0, 4));

        AttendanceMonthlyStatsView past = service.monthlyStats("2026-11", null, all);

        assertThat(past.requiredWorkdays()).isEqualTo(21);
        assertThat(past.summary().employeeCount()).isEqualTo(2);
        assertThat(past.summary().totalExpectedDays()).isEqualTo(42);
        assertThat(past.summary().presentDays()).isEqualTo(3);
        assertThat(past.summary().missingDays()).isEqualTo(38);
        assertThat(past.summary().attendanceRate()).isEqualByComparingTo("7.14");

        LocalDate futureStart = LocalDate.of(2027, 1, 1);
        LocalDate futureEnd = LocalDate.of(2027, 2, 1);
        when(mapper.countScopedEmployees("ALL", OPERATOR_ID, List.of(), null)).thenReturn(2);
        when(mapper.selectSummaryInScope(futureStart, futureEnd, "ALL", OPERATOR_ID, List.of(), null))
                .thenReturn(new AttendanceSummaryRow());
        AttendanceMonthlyStatsView future = service.monthlyStats("2027-01", null, all);
        assertThat(future.requiredWorkdays()).isZero();
        assertThat(future.summary().missingDays()).isZero();
        assertThat(future.summary().attendanceRate()).isEqualByComparingTo("0.00");

        AttendanceMonthlyStatsView none = service.monthlyStats("2026-12", null,
                new AttendanceScope(DataScopeType.NONE, OPERATOR_ID, List.of()));
        assertThat(none.summary().employeeCount()).isZero();
        assertThat(none.summary().totalExpectedDays()).isZero();
        assertCode(() -> service.monthlyStats("2026-12", 0L, all), ResultCode.BAD_REQUEST);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pageRecordsValidatesAndMapsScopes() {
        List<Long> deptIds = List.of(10L, 11L);
        AttendanceScope deptScope = new AttendanceScope(DataScopeType.DEPT_AND_CHILD, OPERATOR_ID, deptIds);
        when(mapper.selectRecordPage(any(Page.class), eq(LocalDate.of(2026, 12, 1)),
                eq(LocalDate.of(2027, 1, 1)), eq(TARGET_ID), eq("LATE"), eq("员工"), eq("DEPT_AND_CHILD"),
                eq(OPERATOR_ID), eq(deptIds), eq(10L))).thenAnswer(inv -> {
                    Page<AttendanceRecord> page = inv.getArgument(0);
                    page.setTotal(1);
                    page.setRecords(List.of(record(7L, TODAY, "LATE")));
                    return page;
                });

        PageResult<AttendanceRecordView> result = service.pageRecords(
                "2026-12", TARGET_ID, 10L, " late ", " 员工 ", 1, 10, deptScope);

        assertThat(result.total()).isEqualTo(1);
        assertThat(result.records()).hasSize(1);
        assertThat(result.records().get(0).status()).isEqualTo("LATE");

        PageResult<AttendanceRecordView> none = service.pageRecords(
                "2026-12", null, null, null, null, 1, 10,
                new AttendanceScope(DataScopeType.NONE, OPERATOR_ID, List.of()));
        assertThat(none.total()).isZero();

        assertCode(() -> service.pageRecords("2026-12", null, null, null, null, 0, 10, deptScope), ResultCode.BAD_REQUEST);
        assertCode(() -> service.pageRecords("2026-12", null, null, null, null, 1, 101, deptScope), ResultCode.BAD_REQUEST);
        assertCode(() -> service.pageRecords("2026-12", 0L, null, null, null, 1, 10, deptScope), ResultCode.BAD_REQUEST);
        assertCode(() -> service.pageRecords("2026-12", null, null, "DONE", null, 1, 10, deptScope), ResultCode.BAD_REQUEST);
        assertCode(() -> service.pageRecords("2026-12", null, null, null, "x".repeat(65), 1, 10, deptScope),
                ResultCode.BAD_REQUEST);
    }

    @Test
    void listsScopedEmployeesAndValidatesKeyword() {
        AttendanceEmployeeRow row = employee(TARGET_ID, "员工乙");
        row.setUsername("emp2");
        when(mapper.selectScopedEmployees("ALL", OPERATOR_ID, List.of(), null, "员工"))
                .thenReturn(List.of(row));
        AttendanceScope all = new AttendanceScope(DataScopeType.ALL, OPERATOR_ID, List.of());

        var employees = service.listEmployees(" 员工 ", all);
        assertThat(employees).hasSize(1);
        assertThat(employees.get(0).displayName()).isEqualTo("员工乙");
        assertThat(employees.get(0).username()).isEqualTo("emp2");
        assertThat(service.listEmployees(null,
                new AttendanceScope(DataScopeType.DEPT, OPERATOR_ID, List.of()))).isEmpty();
        assertCode(() -> service.listEmployees("x".repeat(65), all), ResultCode.BAD_REQUEST);
    }

    @Test
    void myAnnualLeaveCombinesBalanceApplicationsAndMonthlyUsage() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        LeaveBalance balance = new LeaveBalance();
        balance.setUserId(OPERATOR_ID);
        balance.setBalanceYear(2026);
        balance.setTotalDays(new BigDecimal("10.0"));
        balance.setUsedDays(new BigDecimal("4.5"));
        balance.setFrozenDays(new BigDecimal("1.0"));
        when(balanceMapper.selectByUserAndYear(OPERATOR_ID, 2026)).thenReturn(balance);
        when(mapper.selectAnnualApplications(OPERATOR_ID, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(List.of(
                        app(1L, "LV-2026-001", LocalDate.of(2026, 3, 2), new BigDecimal("2.0"), "0.0", "APPROVED"),
                        app(2L, "LV-2026-002", LocalDate.of(2026, 3, 10), new BigDecimal("3.0"), "0.5", "CLOSED"),
                        app(3L, "LV-2026-003", LocalDate.of(2026, 7, 1), new BigDecimal("1.0"), "0.0", "RUNNING"),
                        app(4L, "LV-2026-004", LocalDate.of(2026, 8, 1), new BigDecimal("1.0"), "0.0", "REJECTED"),
                        app(5L, "LV-2026-005", LocalDate.of(2026, 9, 1), new BigDecimal("1.0"), "0.0", "WITHDRAWN")));

        AnnualLeaveMineView view = service.myAnnualLeave(2026, OPERATOR_ID);

        assertThat(view.initialized()).isTrue();
        assertThat(view.totalDays()).isEqualByComparingTo("10.0");
        assertThat(view.usedDays()).isEqualByComparingTo("4.5");
        assertThat(view.frozenDays()).isEqualByComparingTo("1.0");
        assertThat(view.availableDays()).isEqualByComparingTo("4.5");
        assertThat(view.applicationCount()).isEqualTo(5);
        assertThat(view.approvedCount()).isEqualTo(1);
        assertThat(view.closedCount()).isEqualTo(1);
        assertThat(view.runningCount()).isEqualTo(1);
        assertThat(view.rejectedCount()).isEqualTo(1);
        assertThat(view.withdrawnCount()).isEqualTo(1);
        assertThat(view.monthlyUsage()).hasSize(12);
        assertThat(view.monthlyUsage().get(2).days()).isEqualByComparingTo("4.5");
        assertThat(view.monthlyUsage().get(6).days()).isEqualByComparingTo("0.0");
        assertThat(view.applications()).hasSize(5);
    }

    @Test
    void myAnnualLeaveUsesDefaultQuotaWhenBalanceMissingAndValidates() {
        when(mapper.selectActiveEmployee(OPERATOR_ID)).thenReturn(employee(OPERATOR_ID, "谢雨峰"));
        when(balanceMapper.selectByUserAndYear(OPERATOR_ID, 2026)).thenReturn(null);
        when(mapper.selectAnnualApplications(OPERATOR_ID, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1)))
                .thenReturn(List.of());

        AnnualLeaveMineView view = service.myAnnualLeave(null, OPERATOR_ID);

        assertThat(view.year()).isEqualTo(2026);
        assertThat(view.initialized()).isFalse();
        assertThat(view.totalDays()).isEqualByComparingTo("5.0");
        assertThat(view.availableDays()).isEqualByComparingTo("5.0");
        assertThat(view.monthlyUsage()).hasSize(12);
        assertThat(view.applications()).isEmpty();
        assertCode(() -> service.myAnnualLeave(1999, OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> service.myAnnualLeave(2101, OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> service.myAnnualLeave(2026, 0L), ResultCode.UNAUTHORIZED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void annualLeaveStatsMapsRowsSummaryAndValidates() {
        List<Long> deptIds = List.of(10L);
        AttendanceScope dept = new AttendanceScope(DataScopeType.DEPT, OPERATOR_ID, deptIds);
        AnnualLeaveSummaryEntityRow totals = new AnnualLeaveSummaryEntityRow();
        totals.setEmployeeCount(2);
        totals.setInitializedCount(1);
        totals.setTotalDays(new BigDecimal("15.0"));
        totals.setUsedDays(new BigDecimal("4.5"));
        totals.setFrozenDays(new BigDecimal("1.0"));
        totals.setAvailableDays(new BigDecimal("9.5"));
        when(mapper.selectAnnualLeaveStatsSummary(2026, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1),
                new BigDecimal("5.0"), "DEPT", OPERATOR_ID, deptIds, null, null)).thenReturn(totals);
        when(mapper.selectAnnualLeaveStatsPage(any(Page.class), eq(2026), eq(LocalDate.of(2026, 1, 1)),
                eq(LocalDate.of(2027, 1, 1)), eq(new BigDecimal("5.0")), eq("DEPT"), eq(OPERATOR_ID), eq(deptIds),
                isNull(), isNull())).thenAnswer(inv -> {
                    Page<AnnualLeaveStatEntityRow> page = inv.getArgument(0);
                    page.setTotal(2);
                    page.setRecords(List.of(statRow(TARGET_ID, 1, "1.0")));
                    return page;
                });

        AnnualLeaveStatsView view = service.annualLeaveStats(2026, null, null, 1, 10, dept);

        assertThat(view.year()).isEqualTo(2026);
        assertThat(view.total()).isEqualTo(2);
        assertThat(view.summary().employeeCount()).isEqualTo(2);
        assertThat(view.summary().utilizationRate()).isEqualByComparingTo("30.00");
        assertThat(view.records()).hasSize(1);
        assertThat(view.records().get(0).initialized()).isTrue();
        assertThat(view.records().get(0).annualApplicationCount()).isEqualTo(2);

        AnnualLeaveStatsView none = service.annualLeaveStats(2026, null, null, 1, 10,
                new AttendanceScope(DataScopeType.NONE, OPERATOR_ID, List.of()));
        assertThat(none.records()).isEmpty();
        assertThat(none.summary().employeeCount()).isZero();
        assertThat(none.summary().utilizationRate()).isEqualByComparingTo("0.00");
        assertCode(() -> service.annualLeaveStats(1999, null, null, 1, 10, dept), ResultCode.BAD_REQUEST);
        assertCode(() -> service.annualLeaveStats(2026, 0L, null, 1, 10, dept), ResultCode.BAD_REQUEST);
        assertCode(() -> service.annualLeaveStats(2026, null, null, 0, 10, dept), ResultCode.BAD_REQUEST);
        assertCode(() -> service.annualLeaveStats(2026, null, "x".repeat(65), 1, 10, dept), ResultCode.BAD_REQUEST);
    }

    @Test
    void attendancePropertiesRejectInvalidRanges() {
        assertThatThrownBy(() -> new AttendanceProperties(
                java.time.LocalTime.of(18, 0), java.time.LocalTime.of(9, 0), 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AttendanceProperties(
                java.time.LocalTime.of(9, 0), java.time.LocalTime.of(18, 0), 241, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new AttendanceProperties(null, null, null, null).workStart())
                .isEqualTo(java.time.LocalTime.of(9, 0));
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private static Clock fixedClock(LocalDateTime time) {
        return Clock.fixed(time.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    }

    private static AttendanceEmployeeRow employee(Long id, String realName) {
        AttendanceEmployeeRow row = new AttendanceEmployeeRow();
        row.setUserId(id);
        row.setUsername("user" + id);
        row.setRealName(realName);
        row.setDeptId(10L);
        row.setDeptName("研发部");
        return row;
    }

    private static AttendanceRecord record(Long id, LocalDate date, String status) {
        AttendanceRecord record = new AttendanceRecord();
        record.setId(id);
        record.setUserId(OPERATOR_ID);
        record.setUserName("谢雨峰");
        record.setDeptId(10L);
        record.setDeptName("研发部");
        record.setAttendanceDate(date);
        record.setStatus(status);
        record.setSource("CLOCK");
        record.setLateMinutes(0);
        record.setEarlyLeaveMinutes(0);
        record.setWorkMinutes(0);
        record.setCreatedBy(OPERATOR_ID);
        record.setUpdatedBy(OPERATOR_ID);
        record.setCreatedAt(date.atTime(9, 0));
        record.setUpdatedAt(date.atTime(9, 0));
        return record;
    }

    private static AttendanceSummaryRow summaryRow(int normal, int late, int early, int absent, int leave,
            int trip, int field, int rest, int scheduled) {
        AttendanceSummaryRow row = new AttendanceSummaryRow();
        row.setRecordDays(normal + late + early + absent + leave + trip + field + rest);
        row.setNormalDays(normal);
        row.setLateDays(late);
        row.setEarlyLeaveDays(early);
        row.setAbsentDays(absent);
        row.setLeaveDays(leave);
        row.setBusinessTripDays(trip);
        row.setFieldDays(field);
        row.setRestDays(rest);
        row.setLateOccurrences(late);
        row.setEarlyLeaveOccurrences(early);
        row.setWorkMinutes(480L * (normal + late + early));
        row.setScheduledRecordedDays(scheduled);
        return row;
    }

    private static AnnualLeaveApplicationRow app(Long id, String no, LocalDate start, BigDecimal total,
            String cancelled, String status) {
        AnnualLeaveApplicationRow row = new AnnualLeaveApplicationRow();
        row.setId(id);
        row.setApplyNo(no);
        row.setStartDate(start);
        row.setEndDate(start);
        row.setTotalDays(total);
        row.setCancelledDays(new BigDecimal(cancelled));
        row.setStatus(status);
        row.setCreatedAt(start.atStartOfDay());
        return row;
    }

    private static AnnualLeaveStatEntityRow statRow(Long userId, int initialized, String frozen) {
        AnnualLeaveStatEntityRow row = new AnnualLeaveStatEntityRow();
        row.setUserId(userId);
        row.setUsername("emp" + userId);
        row.setRealName("员工乙");
        row.setDeptId(10L);
        row.setDeptName("研发部");
        row.setTotalDays(new BigDecimal("10.0"));
        row.setUsedDays(new BigDecimal("4.5"));
        row.setFrozenDays(new BigDecimal(frozen));
        row.setAvailableDays(new BigDecimal("10.0").subtract(new BigDecimal("4.5")).subtract(new BigDecimal(frozen)));
        row.setInitialized(initialized);
        row.setAnnualApplicationCount(2);
        row.setRunningCount(1);
        row.setApprovedCount(1);
        row.setClosedCount(0);
        return row;
    }

    private static int anyInt() {
        return org.mockito.ArgumentMatchers.anyInt();
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable, ResultCode code) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(code);
    }
}