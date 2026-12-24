package com.oa.business.leave.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

/**
 * 请假日期/时段展开与销假天数计算器（纯函数，无数据库依赖）。
 *
 * <p>工作日定义为周一至周五（当前未接入法定节假日日历，后续可在考勤模块扩展）；
 * 单日为 FULL(1.0 天)/AM(0.5 天)/PM(0.5 天)，多日首尾按开始/结束时段截取，中间工作日为 FULL。</p>
 */
public final class LeaveDateCalculator {

    private static final BigDecimal HALF_DAY = new BigDecimal("0.5");
    private static final BigDecimal ONE_DAY = new BigDecimal("1.0");

    private LeaveDateCalculator() {
    }

    /**
     * 请假明细草稿。
     *
     * @param leaveDate 工作日
     * @param period    FULL / AM / PM
     * @param days      1.0 或 0.5
     */
    public record LeaveSlot(LocalDate leaveDate, String period, BigDecimal days) {
    }

    /**
     * 将请假起止日期与时段展开为逐工作日明细。
     *
     * @throws BusinessException 日期非法、跨自然年、有工作日限制冲突、无工作日或超出天数/跨度上限
     */
    public static List<LeaveSlot> expand(
            LocalDate startDate,
            LocalDate endDate,
            String startPeriod,
            String endPeriod,
            int maxApplyDays,
            int maxCalendarSpanDays) {
        if (startDate == null || endDate == null) {
            throw badRequest("请假开始日期与结束日期不能为空");
        }
        if (startDate.isAfter(endDate)) {
            throw badRequest("请假开始日期不能晚于结束日期");
        }
        String normalizedStartPeriod = startPeriod == null || startPeriod.isBlank()
                ? LeaveConstants.PERIOD_AM : normalizePeriod(startPeriod, "开始时段");
        String normalizedEndPeriod = endPeriod == null || endPeriod.isBlank()
                ? LeaveConstants.PERIOD_PM : normalizePeriod(endPeriod, "结束时段");
        if (startDate.getYear() != endDate.getYear()) {
            throw badRequest("请假日期不能跨自然年，请按年度拆分申请");
        }
        if (endDate.getYear() < 2000 || endDate.getYear() > 2100) {
            throw badRequest("请假日期年份必须在 2000~2100 之间");
        }
        long calendarDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (calendarDays > maxCalendarSpanDays) {
            throw badRequest("请假日期跨度不能超过 " + maxCalendarSpanDays + " 个自然日");
        }
        if (startDate.equals(endDate)
                && LeaveConstants.PERIOD_PM.equals(normalizedStartPeriod)
                && LeaveConstants.PERIOD_AM.equals(normalizedEndPeriod)) {
            throw badRequest("同一天请假开始时段不能晚于结束时段");
        }

        List<LeaveSlot> slots = new ArrayList<>();
        BigDecimal totalDays = BigDecimal.ZERO.setScale(1);
        for (LocalDate current = startDate; !current.isAfter(endDate); current = current.plusDays(1)) {
            if (isWeekend(current)) {
                continue;
            }
            String period = resolvePeriod(current, startDate, endDate, normalizedStartPeriod, normalizedEndPeriod);
            BigDecimal days = LeaveConstants.PERIOD_FULL.equals(period) ? ONE_DAY : HALF_DAY;
            slots.add(new LeaveSlot(current, period, days));
            totalDays = totalDays.add(days);
        }
        if (slots.isEmpty()) {
            throw badRequest("请假日期范围内没有工作日");
        }
        if (totalDays.compareTo(BigDecimal.valueOf(maxApplyDays)) > 0) {
            throw badRequest("单次请假天数不能超过 " + maxApplyDays + " 天");
        }
        return List.copyOf(slots);
    }

    /**
     * 计算截至实际结束边界（含）已使用的请假天数（以 0.5 天为单位，可拆分 FULL 明细）。
     *
     * @param slots           原请假明细
     * @param actualEndDate   实际结束日期
     * @param actualEndPeriod 实际结束时时段（AM 表示上午结束、下午销假；PM 表示全天结束）
     */
    public static BigDecimal calculateTakenDays(
            List<LeaveSlot> slots,
            LocalDate actualEndDate,
            String actualEndPeriod) {
        if (actualEndDate == null) {
            throw badRequest("实际结束日期不能为空");
        }
        String cutoffPeriod = actualEndPeriod == null || actualEndPeriod.isBlank()
                ? LeaveConstants.PERIOD_PM : normalizePeriod(actualEndPeriod, "实际结束时时段");
        BigDecimal taken = BigDecimal.ZERO.setScale(1);
        if (slots == null || slots.isEmpty()) {
            return taken;
        }
        for (LeaveSlot slot : slots) {
            LocalDate date = slot.leaveDate();
            if (date.isBefore(actualEndDate)) {
                taken = taken.add(slot.days());
            } else if (date.isEqual(actualEndDate)) {
                if (LeaveConstants.PERIOD_FULL.equals(slot.period())) {
                    taken = taken.add(LeaveConstants.PERIOD_AM.equals(cutoffPeriod) ? HALF_DAY : ONE_DAY);
                } else if (LeaveConstants.PERIOD_AM.equals(slot.period())) {
                    taken = taken.add(HALF_DAY);
                } else if (LeaveConstants.PERIOD_PM.equals(cutoffPeriod)) {
                    taken = taken.add(HALF_DAY);
                }
            }
        }
        return taken;
    }

    private static String resolvePeriod(
            LocalDate current,
            LocalDate startDate,
            LocalDate endDate,
            String startPeriod,
            String endPeriod) {
        if (startDate.equals(endDate)) {
            if (LeaveConstants.PERIOD_AM.equals(startPeriod) && LeaveConstants.PERIOD_AM.equals(endPeriod)) {
                return LeaveConstants.PERIOD_AM;
            }
            if (LeaveConstants.PERIOD_PM.equals(startPeriod) && LeaveConstants.PERIOD_PM.equals(endPeriod)) {
                return LeaveConstants.PERIOD_PM;
            }
            return LeaveConstants.PERIOD_FULL;
        }
        if (current.equals(startDate)) {
            return LeaveConstants.PERIOD_AM.equals(startPeriod)
                    ? LeaveConstants.PERIOD_FULL : LeaveConstants.PERIOD_PM;
        }
        if (current.equals(endDate)) {
            return LeaveConstants.PERIOD_PM.equals(endPeriod)
                    ? LeaveConstants.PERIOD_FULL : LeaveConstants.PERIOD_AM;
        }
        return LeaveConstants.PERIOD_FULL;
    }

    private static boolean isWeekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    public static String normalizePeriod(String period, String label) {
        if (period == null || period.isBlank()) {
            throw badRequest(label + "不能为空");
        }
        String normalized = period.trim().toUpperCase();
        if (!LeaveConstants.REQUEST_PERIODS.contains(normalized)) {
            throw badRequest(label + "只支持 AM 或 PM");
        }
        return normalized;
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}