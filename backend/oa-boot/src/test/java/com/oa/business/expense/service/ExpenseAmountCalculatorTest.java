package com.oa.business.expense.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.Test;

/**
 * 报销金额计算纯函数单元测试（Task5.3）。
 */
class ExpenseAmountCalculatorTest {

    @Test
    void normalizesValidItemAmountToTwoDecimals() {
        assertThat(ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("12")))
                .isEqualTo(new BigDecimal("12.00"));
        assertThat(ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("1000000")))
                .isEqualTo(new BigDecimal("1000000.00"));
        assertThat(ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("0.01")))
                .isEqualTo(new BigDecimal("0.01"));
    }

    @Test
    void rejectsNullZeroNegativeAndMoreThanTwoDecimalPlaces() {
        assertMessage(() -> ExpenseAmountCalculator.normalizeItemAmount(null), "费用金额不能为空");
        assertMessage(() -> ExpenseAmountCalculator.normalizeItemAmount(BigDecimal.ZERO), "费用金额必须大于 0");
        assertMessage(() -> ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("-1.00")), "费用金额必须大于 0");
        assertMessage(() -> ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("1.005")),
                "费用金额最多保留两位小数");
    }

    @Test
    void rejectsItemAmountAboveSingleLimit() {
        assertMessage(() -> ExpenseAmountCalculator.normalizeItemAmount(new BigDecimal("1000000.01")),
                "单条费用金额不能超过 1000000.00 元");
    }

    @Test
    void sumsAmountsAndValidatesTotal() {
        assertThat(ExpenseAmountCalculator.sumAndValidate(List.of(
                new BigDecimal("1200.50"), new BigDecimal("800"), new BigDecimal("0.25"))))
                .isEqualTo(new BigDecimal("2000.75"));
        assertThat(ExpenseAmountCalculator.sumAndValidate(List.of())).isEqualTo(new BigDecimal("0.00"));
        assertThat(ExpenseAmountCalculator.sumAndValidate(null)).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void rejectsTotalAboveNineMillionLimit() {
        assertMessage(() -> ExpenseAmountCalculator.sumAndValidate(List.of(
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        new BigDecimal("1000000.00"), new BigDecimal("1000000.00"),
                        new BigDecimal("1.00"))),
                "报销总金额不能超过 9999999.99 元");
    }

    @Test
    void scalesDisplayAmountsWithoutChangingValue() {
        assertThat(ExpenseAmountCalculator.scaleAmount(null)).isEqualTo(new BigDecimal("0.00"));
        assertThat(ExpenseAmountCalculator.scaleAmount(new BigDecimal("12.5"))).isEqualTo(new BigDecimal("12.50"));
        assertThat(ExpenseAmountCalculator.scaleAmount(new BigDecimal("12.50"))).isEqualTo(new BigDecimal("12.50"));
    }

    private static void assertMessage(ThrowingCall call, String expectedMessage) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .hasMessage(expectedMessage)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.BAD_REQUEST);
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run();
    }
}