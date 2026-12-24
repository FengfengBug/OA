package com.oa.business.procurement.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

/**
 * 采购金额计算与规范化纯函数（Task5.4）。
 *
 * <p>金额统一两位小数，禁止静默舍入：数量、单价、数量×单价与汇总金额超出精度、超出上限或非正数均直接拒绝。
 * 数量上限 99,999.99、单价上限 999,999.99、单条明细金额上限 1,000,000.00、整单汇总上限 9,999,999.99，
 * 与数据库 V8 的 DECIMAL/CHECK 契约一致。</p>
 */
public final class PurchaseAmountCalculator {

    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX_QUANTITY = new BigDecimal("99999.99");
    public static final BigDecimal MAX_UNIT_PRICE = new BigDecimal("999999.99");
    public static final BigDecimal MAX_ITEM_AMOUNT = new BigDecimal("1000000.00");
    public static final BigDecimal MAX_TOTAL_AMOUNT = new BigDecimal("9999999.99");
    private static final int SCALE = 2;

    private PurchaseAmountCalculator() {
    }

    /**
     * 规范化数量：必填、最多两位小数、大于 0 且不超过 99,999.99。
     */
    public static BigDecimal normalizeQuantity(BigDecimal quantity) {
        if (quantity == null) {
            throw badRequest("采购数量不能为空");
        }
        BigDecimal normalized = scaleExact(quantity, "采购数量最多保留两位小数");
        if (normalized.signum() <= 0) {
            throw badRequest("采购数量必须大于 0");
        }
        if (normalized.compareTo(MAX_QUANTITY) > 0) {
            throw badRequest("采购数量不能超过 99999.99");
        }
        return normalized;
    }

    /**
     * 规范化单价：必填、最多两位小数、大于 0 且不超过 999,999.99。
     */
    public static BigDecimal normalizeUnitPrice(BigDecimal unitPrice) {
        if (unitPrice == null) {
            throw badRequest("采购单价不能为空");
        }
        BigDecimal normalized = scaleExact(unitPrice, "采购单价最多保留两位小数");
        if (normalized.signum() <= 0) {
            throw badRequest("采购单价必须大于 0");
        }
        if (normalized.compareTo(MAX_UNIT_PRICE) > 0) {
            throw badRequest("采购单价不能超过 999999.99 元");
        }
        return normalized;
    }

    /**
     * 计算行金额 = 数量 × 单价：结果必须恰好两位小数、大于 0 且不超过 1,000,000.00 元。
     */
    public static BigDecimal calculateItemAmount(BigDecimal quantity, BigDecimal unitPrice) {
        BigDecimal normalizedQuantity = normalizeQuantity(quantity);
        BigDecimal normalizedUnitPrice = normalizeUnitPrice(unitPrice);
        BigDecimal amount = scaleExact(
                normalizedQuantity.multiply(normalizedUnitPrice),
                "采购明细金额最多保留两位小数（数量×单价）");
        if (amount.signum() <= 0) {
            throw badRequest("采购明细金额必须大于 0");
        }
        if (amount.compareTo(MAX_ITEM_AMOUNT) > 0) {
            throw badRequest("单条采购明细金额不能超过 1000000.00 元");
        }
        return amount;
    }

    /**
     * 汇总明细金额并校验上限；明细不能为空。
     */
    public static BigDecimal sumAndValidate(List<BigDecimal> amounts) {
        if (amounts == null || amounts.isEmpty()) {
            throw badRequest("采购明细不能为空");
        }
        BigDecimal total = ZERO;
        for (BigDecimal amount : amounts) {
            if (amount == null) {
                throw badRequest("采购明细金额不能为空");
            }
            BigDecimal normalized = scaleExact(amount, "采购明细金额最多保留两位小数");
            if (normalized.signum() <= 0) {
                throw badRequest("采购明细金额必须大于 0");
            }
            total = total.add(normalized);
            if (total.compareTo(MAX_TOTAL_AMOUNT) > 0) {
                throw badRequest("采购总金额不能超过 9999999.99 元");
            }
        }
        return total.setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    /**
     * 输出金额统一保留两位小数（只做展示补零，不改变业务值）。
     */
    public static BigDecimal scaleAmount(BigDecimal value) {
        return value == null ? ZERO : value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private static BigDecimal scaleExact(BigDecimal value, String errorMessage) {
        try {
            return value.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw badRequest(errorMessage);
        }
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}