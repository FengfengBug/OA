package com.oa.business.expense.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 报销明细展示项（Task5.3）。
 */
public record ExpenseItemView(
        Long id,
        LocalDate expenseDate,
        String category,
        String description,
        BigDecimal amount,
        String remark) {
}