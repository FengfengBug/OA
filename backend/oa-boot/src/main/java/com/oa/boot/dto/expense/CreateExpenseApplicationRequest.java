package com.oa.boot.dto.expense;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 提交报销申请请求（Task5.3）。
 *
 * <p>总金额由服务端根据明细金额汇总计算，请求不接收客户端总金额。</p>
 *
 * @param title      报销标题/事由
 * @param remark     报销备注（可选）
 * @param items      费用明细（至少 1 条，最多 50 条）
 * @param invoiceIds 已上传发票 ID 列表（可选，最多 20 张；需为本人上传且未绑定其他报销单）
 */
@Schema(description = "提交报销申请请求")
public record CreateExpenseApplicationRequest(
        @Schema(description = "报销标题/事由", example = "上海客户拜访差旅报销",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "报销标题不能为空")
        @Size(max = 128, message = "报销标题长度不能超过 128")
        String title,

        @Schema(description = "报销备注（可选）", example = "已附电子发票 2 张")
        @Size(max = 500, message = "报销备注长度不能超过 500")
        String remark,

        @Schema(description = "费用明细（至少 1 条，最多 50 条）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "报销明细不能为空")
        @Size(max = 50, message = "报销明细不能超过 50 条")
        List<@NotNull(message = "报销明细不能为空") @Valid ExpenseItemRequest> items,

        @Schema(description = "已上传发票 ID 列表（可选，最多 20 张；需先调用上传发票接口）")
        @Size(max = 100, message = "发票数量不能超过 100 张")
        List<@NotNull(message = "发票 ID 不能为空") @Positive(message = "发票 ID 必须大于 0") Long> invoiceIds) {
}