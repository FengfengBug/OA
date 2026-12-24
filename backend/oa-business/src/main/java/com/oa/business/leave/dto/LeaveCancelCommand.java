package com.oa.business.leave.dto;

import java.time.LocalDate;

/**
 * 办理销假的命令。
 *
 * @param actualEndDate   实际请假结束日期（须在请假开始/结束日期之间）
 * @param actualEndPeriod 实际结束时时段（AM/PM，默认 PM）；该时段及之前的请假时段视为已使用，之后自动销假
 * @param reason          销假原因（可选）
 */
public record LeaveCancelCommand(
        LocalDate actualEndDate,
        String actualEndPeriod,
        String reason) {
}