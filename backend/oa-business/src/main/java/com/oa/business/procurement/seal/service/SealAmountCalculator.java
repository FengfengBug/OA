package com.oa.business.procurement.seal.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

/**
 * 用印合同/文件金额规范化纯函数（Task5.4）。
 *
 * <p>合同金额可为空（非合同类用印按 0.00 处理），最多两位小数、不得为负、上限 9,999,999.99 元。</p>
 */
public final class SealAmountCalculator {

    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX_CONTRACT_AMOUNT = new BigDecimal("9999999.99");
    private static final int SCALE = 2;

    private SealAmountCalculator() {
    }

    public static BigDecimal normalizeContractAmount(BigDecimal amount) {
        if (amount == null) {
            return ZERO;
        }
        BigDecimal normalized;
        try {
            normalized = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw badRequest("合同金额最多保留两位小数");
        }
        if (normalized.signum() < 0) {
            throw badRequest("合同金额不能小于 0");
        }
        if (normalized.compareTo(MAX_CONTRACT_AMOUNT) > 0) {
            throw badRequest("合同金额不能超过 9999999.99 元");
        }
        return normalized;
    }

    public static BigDecimal scaleAmount(BigDecimal value) {
        return value == null ? ZERO : value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}