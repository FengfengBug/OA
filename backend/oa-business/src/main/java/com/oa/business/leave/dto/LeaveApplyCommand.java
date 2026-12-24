package com.oa.business.leave.dto;

import java.time.LocalDate;

/**
 * 提交请假申请的命令。
 *
 * @param leaveType       请假类型（ANNUAL/COMPENSATORY/SICK/PERSONAL/MARRIAGE/MATERNITY/BEREAVEMENT，忽略大小写）
 * @param startDate       开始日期
 * @param endDate         结束日期（不得跨自然年）
 * @param startPeriod     开始时段（AM/PM，默认 AM）
 * @param endPeriod       结束时段（AM/PM，默认 PM）
 * @param reason          请假事由
 * @param contactPhone    紧急联系电话（可选）
 * @param handoverRemark  工作交接说明（可选）
 */
public record LeaveApplyCommand(
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        String startPeriod,
        String endPeriod,
        String reason,
        String contactPhone,
        String handoverRemark) {
}