package com.oa.business.leave.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.oa.business.leave.service.LeaveDateCalculator.LeaveSlot;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.Test;

/**
 * 请假日期展开与销假天数计算器单元测试（Task5.2）。
 */
class LeaveDateCalculatorTest {

    private static final LocalDate MON = LocalDate.of(2026, 12, 28);
    private static final LocalDate TUE = LocalDate.of(2026, 12, 29);
    private static final LocalDate WED = LocalDate.of(2026, 12, 30);
    private static final LocalDate FRI = LocalDate.of(2026, 12, 25);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 26);

    @Test
    void expandsSingleDayByPeriod() {
        assertThat(LeaveDateCalculator.expand(MON, MON, "AM", "AM", 60, 92))
                .containsExactly(new LeaveSlot(MON, "AM", new BigDecimal("0.5")));
        assertThat(LeaveDateCalculator.expand(MON, MON, "PM", "PM", 60, 92))
                .containsExactly(new LeaveSlot(MON, "PM", new BigDecimal("0.5")));
        assertThat(LeaveDateCalculator.expand(MON, MON, "AM", "PM", 60, 92))
                .containsExactly(new LeaveSlot(MON, "FULL", new BigDecimal("1.0")));
        assertThat(LeaveDateCalculator.expand(MON, MON, null, null, 60, 92))
                .containsExactly(new LeaveSlot(MON, "FULL", new BigDecimal("1.0")));

        assertBadRequest(() -> LeaveDateCalculator.expand(MON, MON, "PM", "AM", 60, 92),
                "同一天请假开始时段不能晚于结束时段");
    }

    @Test
    void expandsMultiDayAndSkipsWeekend() {
        // 2026-12-25 周五 → 2026-12-28 周一（跨周末）：周五全天、周一全天
        List<LeaveSlot> slots = LeaveDateCalculator.expand(FRI, MON, "AM", "PM", 60, 92);
        assertThat(slots).containsExactly(
                new LeaveSlot(FRI, "FULL", new BigDecimal("1.0")),
                new LeaveSlot(MON, "FULL", new BigDecimal("1.0")));

        // 开始时段为 PM、结束时段为 AM：首日 PM(0.5)、末日 AM(0.5)
        List<LeaveSlot> partial = LeaveDateCalculator.expand(FRI, TUE, "PM", "AM", 60, 92);
        assertThat(partial).containsExactly(
                new LeaveSlot(FRI, "PM", new BigDecimal("0.5")),
                new LeaveSlot(MON, "FULL", new BigDecimal("1.0")),
                new LeaveSlot(TUE, "AM", new BigDecimal("0.5")));

        // 开始日期落在周六时，首个工作日周一按全天计算
        assertThat(LeaveDateCalculator.expand(SAT, MON, "PM", "PM", 60, 92))
                .containsExactly(new LeaveSlot(MON, "FULL", new BigDecimal("1.0")));
    }

    @Test
    void rejectsWeekendOnlyAndInvalidRanges() {
        assertBadRequest(() -> LeaveDateCalculator.expand(SAT, LocalDate.of(2026, 12, 27), "AM", "PM", 60, 92),
                "请假日期范围内没有工作日");
        assertBadRequest(() -> LeaveDateCalculator.expand(WED, MON, "AM", "PM", 60, 92),
                "请假开始日期不能晚于结束日期");
        assertBadRequest(() -> LeaveDateCalculator.expand(LocalDate.of(2026, 12, 31),
                LocalDate.of(2027, 1, 4), "AM", "PM", 60, 92),
                "请假日期不能跨自然年");
        assertBadRequest(() -> LeaveDateCalculator.expand(MON, WED, "FULL", "PM", 60, 92),
                "开始时段只支持 AM 或 PM");
        assertBadRequest(() -> LeaveDateCalculator.expand(null, WED, "AM", "PM", 60, 92),
                "请假开始日期与结束日期不能为空");
    }

    @Test
    void enforcesMaxWorkingDaysAndCalendarSpan() {
        // 2026-12-28 周一 ~ 2027-01-01 周五跨年不能测上限，改用同一年 2026-10-05 ~ 2026-10-09 5 个工作日
        LocalDate start = LocalDate.of(2026, 10, 5);
        LocalDate end = LocalDate.of(2026, 10, 9);
        assertThat(LeaveDateCalculator.expand(start, end, "AM", "PM", 5, 92)).hasSize(5);
        assertBadRequest(() -> LeaveDateCalculator.expand(start, end, "AM", "PM", 4, 92),
                "单次请假天数不能超过 4 天");
        assertBadRequest(() -> LeaveDateCalculator.expand(MON, WED, "AM", "PM", 60, 2),
                "请假日期跨度不能超过 2 个自然日");
    }

    @Test
    void calculatesTakenDaysSplittingFullDayAtAmBoundary() {
        List<LeaveSlot> slots = LeaveDateCalculator.expand(MON, WED, "AM", "PM", 60, 92);
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, TUE, "AM")).isEqualByComparingTo("1.5");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, TUE, "PM")).isEqualByComparingTo("2.0");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, MON, "AM")).isEqualByComparingTo("0.5");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, WED, "PM")).isEqualByComparingTo("3.0");
    }

    @Test
    void calculatesTakenDaysForHalfDaysAndWeekendBoundary() {
        // 周五 PM + 周一 FULL + 周二 AM
        List<LeaveSlot> slots = LeaveDateCalculator.expand(FRI, TUE, "PM", "AM", 60, 92);
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, SAT, "PM")).isEqualByComparingTo("0.5");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, MON, "AM")).isEqualByComparingTo("1.0");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, TUE, "AM")).isEqualByComparingTo("2.0");
        assertThat(LeaveDateCalculator.calculateTakenDays(slots, FRI, "AM")).isEqualByComparingTo("0.0");
    }

    @Test
    void validateBorrowedParametersAndPeriods() {
        assertBadRequest(() -> LeaveDateCalculator.calculateTakenDays(List.of(), TUE, "FULL"),
                "实际结束时时段只支持 AM 或 PM");
        assertBadRequest(() -> LeaveDateCalculator.calculateTakenDays(List.of(), null, "PM"),
                "实际结束日期不能为空");
        assertThat(LeaveDateCalculator.calculateTakenDays(null, TUE, "AM")).isEqualByComparingTo("0.0");
    }

    private static void assertBadRequest(Runnable action, String expectedMessage) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> {
                    BusinessException business = (BusinessException) ex;
                    assertThat(business.getResultCode()).isEqualTo(ResultCode.BAD_REQUEST);
                    assertThat(business.getMessage()).contains(expectedMessage);
                });
    }
}