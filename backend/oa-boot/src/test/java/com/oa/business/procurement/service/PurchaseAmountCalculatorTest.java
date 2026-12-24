package com.oa.business.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import com.oa.business.procurement.purchase.service.PurchaseAmountCalculator;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.Test;

/**
 * 采购金额计算纯函数单元测试（Task5.4）。
 */
class PurchaseAmountCalculatorTest {

    @Test
    void normalizesQuantityAndUnitPriceToTwoDecimals() {
        assertThat(PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("2")))
                .isEqualTo(new BigDecimal("2.00"));
        assertThat(PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("1.5")))
                .isEqualTo(new BigDecimal("1.50"));
        assertThat(PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("6800")))
                .isEqualTo(new BigDecimal("6800.00"));
        assertThat(PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("0.01")))
                .isEqualTo(new BigDecimal("0.01"));
    }

    @Test
    void rejectsInvalidQuantity() {
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeQuantity(null), "采购数量不能为空");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeQuantity(BigDecimal.ZERO), "采购数量必须大于 0");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("-1")), "采购数量必须大于 0");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("1.005")),
                "采购数量最多保留两位小数");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("100000.00")),
                "采购数量不能超过 99999.99");
        assertThat(PurchaseAmountCalculator.normalizeQuantity(new BigDecimal("99999.99")))
                .isEqualTo(new BigDecimal("99999.99"));
    }

    @Test
    void rejectsInvalidUnitPrice() {
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeUnitPrice(null), "采购单价不能为空");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeUnitPrice(BigDecimal.ZERO), "采购单价必须大于 0");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("-0.01")),
                "采购单价必须大于 0");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("10.001")),
                "采购单价最多保留两位小数");
        assertBadRequest(() -> PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("1000000.00")),
                "采购单价不能超过 999999.99 元");
        assertThat(PurchaseAmountCalculator.normalizeUnitPrice(new BigDecimal("999999.99")))
                .isEqualTo(new BigDecimal("999999.99"));
    }

    @Test
    void calculatesLineAmountExactlyAndRejectsExtraPrecisionOrOverflow() {
        assertThat(PurchaseAmountCalculator.calculateItemAmount(new BigDecimal("2"), new BigDecimal("6800")))
                .isEqualTo(new BigDecimal("13600.00"));
        assertThat(PurchaseAmountCalculator.calculateItemAmount(new BigDecimal("1.5"), new BigDecimal("10.00")))
                .isEqualTo(new BigDecimal("15.00"));
        assertThat(PurchaseAmountCalculator.calculateItemAmount(new BigDecimal("1"), new BigDecimal("999999.99")))
                .isEqualTo(new BigDecimal("999999.99"));

        assertBadRequest(
                () -> PurchaseAmountCalculator.calculateItemAmount(new BigDecimal("1.5"), new BigDecimal("10.01")),
                "采购明细金额最多保留两位小数（数量×单价）");
        assertBadRequest(
                () -> PurchaseAmountCalculator.calculateItemAmount(new BigDecimal("2"), new BigDecimal("500000.01")),
                "单条采购明细金额不能超过 1000000.00 元");
    }

    @Test
    void sumsAmountsAndRejectsEmptyOrOverTotalLimit() {
        assertThat(PurchaseAmountCalculator.sumAndValidate(
                List.of(new BigDecimal("13600.00"), new BigDecimal("1499.50"))))
                .isEqualTo(new BigDecimal("15099.50"));
        assertBadRequest(() -> PurchaseAmountCalculator.sumAndValidate(null), "采购明细不能为空");
        assertBadRequest(() -> PurchaseAmountCalculator.sumAndValidate(List.of()), "采购明细不能为空");
        assertBadRequest(() -> PurchaseAmountCalculator.sumAndValidate(
                List.of(new BigDecimal("1000000.00"), new BigDecimal("9000000.00"))),
                "采购总金额不能超过 9999999.99 元");
        assertThat(PurchaseAmountCalculator.sumAndValidate(
                List.of(new BigDecimal("9999999.99")))).isEqualTo(new BigDecimal("9999999.99"));
    }

    @Test
    void scalesAmountForDisplay() {
        assertThat(PurchaseAmountCalculator.scaleAmount(null)).isEqualTo(new BigDecimal("0.00"));
        assertThat(PurchaseAmountCalculator.scaleAmount(new BigDecimal("12.5"))).isEqualTo(new BigDecimal("12.50"));
        assertThat(PurchaseAmountCalculator.scaleAmount(new BigDecimal("12")))
                .isEqualTo(new BigDecimal("12.00"));
    }

    private static void assertBadRequest(Runnable action, String message) {
        BusinessException ex = org.assertj.core.api.Assertions.catchThrowableOfType(
                action::run, BusinessException.class);
        assertThat(ex).isNotNull();
        assertThat(ex.getMessage()).isEqualTo(message);
        assertThat(ex.getResultCode()).isEqualTo(ResultCode.BAD_REQUEST);
    }
}