package com.oa.business.expense.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

/**
 * 报销金额计算与规范化纯函数（Task5.3）。
 *
 * <p>所有金额统一保留两位小数（四舍五入禁止静默舍入，超出精度直接拒绝）；单条明细上限
 * 1,000,000.00 元，单张报销单汇总上限 9,999,999.99 元，与数据库 {@code DECIMAL(12,2)} 契约一致。</p>
 */
public final class ExpenseAmountCalculator {

    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX_ITEM_AMOUNT = new BigDecimal("1000000.00");
    public static final BigDecimal MAX_TOTAL_AMOUNT = new BigDecimal("9999999.99");
    private static final int SCALE = 2;

    private ExpenseAmountCalculator() {
    }

    /**
     * 规范化单条明细金额：必须非空、最多两位小数、大于 0 且不超过单条上限。
     */
    public static BigDecimal normalizeItemAmount(BigDecimal amount) {
        if (amount == null) {
            throw badRequest("费用金额不能为空");
        }
        BigDecimal normalized;
        try {
            normalized = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw badRequest("费用金额最多保留两位小数");
        }
        if (normalized.signum() <= 0) {
            throw badRequest("费用金额必须大于 0");
        }
        if (normalized.compareTo(MAX_ITEM_AMOUNT) > 0) {
            throw badRequest("单条费用金额不能超过 1000000.00 元");
        }
        return normalized;
    }

    /**
     * 汇总明细金额并校验上限。
     */
    public static BigDecimal sumAndValidate(List<BigDecimal> amounts) {
        BigDecimal total = ZERO;
        if (amounts != null) {
            for (BigDecimal amount : amounts) {
                BigDecimal normalized = normalizeItemAmount(amount);
                total = total.add(normalized);
                if (total.compareTo(MAX_TOTAL_AMOUNT) > 0) {
                    throw badRequest("报销总金额不能超过 9999999.99 元");
                }
            }
        }
        return total.setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    /**
     * 数据库读取金额输出前统一保留两位小数（只做展示补零，不改变值）。
     */
    public static BigDecimal scaleAmount(BigDecimal value) {
        return value == null ? ZERO : value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}