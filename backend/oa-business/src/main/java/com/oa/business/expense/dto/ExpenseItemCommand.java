package com.oa.business.expense.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 报销明细命令（Task5.3）。
 *
 * @param expenseDate 费用发生日期
 * @param category    费用类别（TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER）
 * @param description 费用说明
 * @param amount      费用金额（元）
 * @param remark      明细备注（可选）
 */
public record ExpenseItemCommand(
        LocalDate expenseDate,
        String category,
        String description,
        BigDecimal amount,
        String remark) {
}