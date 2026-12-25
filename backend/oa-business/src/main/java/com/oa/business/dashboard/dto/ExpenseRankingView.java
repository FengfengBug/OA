package com.oa.business.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 部门报销排行视图（Task8.1）。
 *
 * @param from                申请创建日期下界（含，缺省不限制）
 * @param to                  申请创建日期上界（含，缺省不限制）
 * @param deptId              部门筛选（缺省不限制）
 * @param limit               返回排行条数上限
 * @param totalDepartments    当前范围内有报销申请的部门总数（未截断前）
 * @param grandTotalAmount    当前范围内全部报销申请总金额（未截断前）
 * @param grandApprovedAmount 当前范围内已通过（APPROVED）报销总金额（未截断前）
 * @param records             排行记录（按申请总金额倒序，最多 limit 条）
 */
public record ExpenseRankingView(
        LocalDate from,
        LocalDate to,
        Long deptId,
        int limit,
        int totalDepartments,
        BigDecimal grandTotalAmount,
        BigDecimal grandApprovedAmount,
        List<ExpenseDeptRankItem> records) {

    public ExpenseRankingView {
        records = records == null ? List.of() : List.copyOf(records);
    }
}