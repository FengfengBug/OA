package com.oa.boot.dto.purchase;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 采购明细请求（Task5.4）。行金额由服务端按 数量 × 单价 计算，请求不接收行金额或总金额。
 *
 * @param itemName      物品名称
 * @param specification 规格型号（可选）
 * @param unit          计量单位（如 台/套/箱）
 * @param quantity      数量（>0，最多两位小数，上限 99999.99）
 * @param unitPrice     单价（元，>0，最多两位小数，上限 999999.99）
 * @param remark        明细备注（可选）
 */
@Schema(description = "采购明细请求")
public record PurchaseItemRequest(
        @Schema(description = "物品名称", example = "高性能笔记本电脑", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "采购物品名称不能为空")
        @Size(max = 128, message = "采购物品名称长度不能超过 128")
        String itemName,

        @Schema(description = "规格型号（可选）", example = "32G/1TB")
        @Size(max = 128, message = "采购规格型号长度不能超过 128")
        String specification,

        @Schema(description = "计量单位", example = "台", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "采购计量单位不能为空")
        @Size(max = 16, message = "采购计量单位长度不能超过 16")
        String unit,

        @Schema(description = "数量（>0，最多两位小数，上限 99999.99）", example = "2",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "采购数量不能为空")
        @DecimalMin(value = "0.01", message = "采购数量必须大于 0")
        @Digits(integer = 5, fraction = 2, message = "采购数量最多 5 位整数、2 位小数")
        BigDecimal quantity,

        @Schema(description = "单价（元，>0，最多两位小数，上限 999999.99）", example = "6800.00",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "采购单价不能为空")
        @DecimalMin(value = "0.01", message = "采购单价必须大于 0")
        @Digits(integer = 6, fraction = 2, message = "采购单价最多 6 位整数、2 位小数")
        BigDecimal unitPrice,

        @Schema(description = "明细备注（可选）", example = "研发部新员工配置")
        @Size(max = 200, message = "采购明细备注长度不能超过 200")
        String remark) {
}