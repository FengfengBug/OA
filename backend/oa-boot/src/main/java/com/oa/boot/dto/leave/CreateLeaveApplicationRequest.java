package com.oa.boot.dto.leave;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 提交请假申请请求（Task5.2）。
 *
 * @param leaveType     请假类型：ANNUAL/COMPENSATORY/SICK/PERSONAL/MARRIAGE/MATERNITY/BEREAVEMENT
 * @param startDate     开始日期（yyyy-MM-dd）
 * @param endDate       结束日期（yyyy-MM-dd，不得跨自然年）
 * @param startPeriod   开始时段：AM/PM（默认 AM）
 * @param endPeriod     结束时段：AM/PM（默认 PM）
 * @param reason        请假事由
 * @param contactPhone  紧急联系电话（可选）
 * @param handoverRemark 工作交接说明（可选）
 */
@Schema(description = "提交请假申请请求")
public record CreateLeaveApplicationRequest(
        @Schema(description = "请假类型：ANNUAL/COMPENSATORY/SICK/PERSONAL/MARRIAGE/MATERNITY/BEREAVEMENT",
                example = "ANNUAL", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请假类型不能为空")
        @Size(max = 16, message = "请假类型长度不能超过 16")
        String leaveType,

        @Schema(description = "开始日期（yyyy-MM-dd）", example = "2026-12-28", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请假开始日期不能为空")
        LocalDate startDate,

        @Schema(description = "结束日期（yyyy-MM-dd，不得跨自然年）", example = "2026-12-30",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请假结束日期不能为空")
        LocalDate endDate,

        @Schema(description = "开始时段：AM 上午 / PM 下午，默认 AM", example = "AM")
        @Size(max = 8, message = "开始时段长度不能超过 8")
        String startPeriod,

        @Schema(description = "结束时段：AM 上午 / PM 下午，默认 PM", example = "PM")
        @Size(max = 8, message = "结束时段长度不能超过 8")
        String endPeriod,

        @Schema(description = "请假事由", example = "处理家庭事务", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "请假事由不能为空")
        @Size(max = 500, message = "请假事由长度不能超过 500")
        String reason,

        @Schema(description = "紧急联系电话（可选）", example = "13800000000")
        @Size(max = 32, message = "紧急联系电话长度不能超过 32")
        String contactPhone,

        @Schema(description = "工作交接说明（可选）", example = "已与同事完成工作交接")
        @Size(max = 500, message = "工作交接说明长度不能超过 500")
        String handoverRemark) {
}