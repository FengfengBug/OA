package com.oa.boot.dto.seal;

import java.math.BigDecimal;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 提交用印申请请求（Task5.4）。
 *
 * @param title          用印标题/事由
 * @param sealType       印章类型：OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER
 * @param documentName   用印文件名称
 * @param copies         用印份数（1~100）
 * @param useDate        用印日期（yyyy-MM-dd，不得早于提交当天）
 * @param contractAmount 涉及合同/文件金额（元，可选；非合同类可为空按 0.00 处理，上限 9999999.99）
 * @param counterparty   合同相对方/文件接收方（可选）
 * @param remark         用印备注（可选）
 */
@Schema(description = "提交用印申请请求")
public record CreateSealApplicationRequest(
        @Schema(description = "用印标题/事由", example = "与上海某科技公司签署年度服务合同用印",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "用印标题不能为空")
        @Size(max = 128, message = "用印标题长度不能超过 128")
        String title,

        @Schema(description = "印章类型：OFFICIAL 公章 / CONTRACT 合同章 / FINANCE 财务章 / LEGAL 法人章 / HR 人事章 / OTHER 其他",
                example = "CONTRACT", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "用印类型不能为空")
        @Size(max = 16, message = "用印类型长度不能超过 16")
        String sealType,

        @Schema(description = "用印文件名称", example = "年度技术服务合同.pdf",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "用印文件名称不能为空")
        @Size(max = 128, message = "用印文件名称长度不能超过 128")
        String documentName,

        @Schema(description = "用印份数（1~100）", example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "用印份数不能为空")
        @Min(value = 1, message = "用印份数必须大于等于 1")
        @Max(value = 100, message = "用印份数不能超过 100")
        Integer copies,

        @Schema(description = "用印日期（yyyy-MM-dd，不得早于提交当天）", example = "2026-12-28",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "用印日期不能为空")
        LocalDate useDate,

        @Schema(description = "涉及合同/文件金额（元，可选；非合同类可为空按 0.00 处理，上限 9999999.99）",
                example = "80000.00")
        @DecimalMin(value = "0.00", message = "合同金额不能小于 0")
        @Digits(integer = 7, fraction = 2, message = "合同金额最多 7 位整数、2 位小数")
        BigDecimal contractAmount,

        @Schema(description = "合同相对方/文件接收方（可选）", example = "上海某科技公司")
        @Size(max = 128, message = "合同相对方长度不能超过 128")
        String counterparty,

        @Schema(description = "用印备注（可选）", example = "客户要求加盖合同章一式两份")
        @Size(max = 500, message = "用印备注长度不能超过 500")
        String remark) {
}