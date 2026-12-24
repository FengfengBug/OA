package com.oa.boot.dto.expense;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 报销明细请求（Task5.3）。
 *
 * @param expenseDate 费用发生日期（不得晚于今天）
 * @param category    费用类别：TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER
 * @param description 费用说明
 * @param amount      费用金额（元，> 0，最多两位小数）
 * @param remark      明细备注（可选）
 */
@Schema(description = "报销明细项")
public record ExpenseItemRequest(
        @Schema(description = "费用发生日期（yyyy-MM-dd，不得晚于今天）", example = "2026-12-20",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "费用发生日期不能为空")
        LocalDate expenseDate,

        @Schema(description = "费用类别：TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER",
                example = "TRAVEL", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "费用类别不能为空")
        @Size(max = 16, message = "费用类别长度不能超过 16")
        String category,

        @Schema(description = "费用说明", example = "武汉至上海高铁往返", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "费用说明不能为空")
        @Size(max = 200, message = "费用说明长度不能超过 200")
        String description,

        @Schema(description = "费用金额（元，最多两位小数，单条不超过 1000000.00）", example = "6800.00",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "费用金额不能为空")
        @DecimalMin(value = "0.01", message = "费用金额必须大于 0")
        @Digits(integer = 8, fraction = 2, message = "费用金额最多 8 位整数、2 位小数")
        BigDecimal amount,

        @Schema(description = "明细备注（可选）", example = "含两晚住宿")
        @Size(max = 200, message = "明细备注长度不能超过 200")
        String remark) {
}