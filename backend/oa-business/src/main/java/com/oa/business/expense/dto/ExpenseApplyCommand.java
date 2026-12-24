package com.oa.business.expense.dto;

import java.util.List;

/**
 * 提交报销申请命令（Task5.3）。
 *
 * @param title      报销标题/事由
 * @param remark     报销备注（可选）
 * @param items      费用明细列表（至少 1 条）
 * @param invoiceIds 已上传发票 ID 列表（可选，最多 20 张）
 */
public record ExpenseApplyCommand(
        String title,
        String remark,
        List<ExpenseItemCommand> items,
        List<Long> invoiceIds) {
}