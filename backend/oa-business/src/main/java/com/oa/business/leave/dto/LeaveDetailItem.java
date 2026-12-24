package com.oa.business.leave.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 请假申请明细项（按工作日/时段拆分）。
 *
 * @param leaveDate 请假日期（工作日）
 * @param period    时段：FULL 全天 / AM 上午 / PM 下午
 * @param days      天数：FULL=1.0，AM/PM=0.5
 * @param remark    明细备注（可为 null）
 */
public record LeaveDetailItem(
        LocalDate leaveDate,
        String period,
        BigDecimal days,
        String remark) {
}