package com.oa.boot.dto.purchase;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 提交采购申请请求（Task5.4）。
 *
 * <p>总金额由服务端根据明细「数量 × 单价」逐行计算并汇总，请求不接收客户端总金额。</p>
 *
 * @param title  采购标题/事由
 * @param remark 采购备注（可选）
 * @param items  采购明细（至少 1 条，最多 50 条）
 */
@Schema(description = "提交采购申请请求")
public record CreatePurchaseApplicationRequest(
        @Schema(description = "采购标题/事由", example = "研发部新员工笔记本电脑采购",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "采购标题不能为空")
        @Size(max = 128, message = "采购标题长度不能超过 128")
        String title,

        @Schema(description = "采购备注（可选）", example = "季度预算内采购")
        @Size(max = 500, message = "采购备注长度不能超过 500")
        String remark,

        @Schema(description = "采购明细（至少 1 条，最多 50 条）", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "采购明细不能为空")
        @Size(max = 50, message = "采购明细不能超过 50 条")
        List<@NotNull(message = "采购明细不能为空") @Valid PurchaseItemRequest> items) {
}