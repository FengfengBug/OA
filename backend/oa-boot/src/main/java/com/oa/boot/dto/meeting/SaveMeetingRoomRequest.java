package com.oa.boot.dto.meeting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 新建/更新会议室请求（Task7.2）。
 *
 * @param name        会议室名称（1–64 字符）
 * @param location    位置（1–128 字符）
 * @param capacity    容纳人数（1–500）
 * @param equipment   设备说明（可选，≤255 字符）
 * @param description 补充说明（可选，≤500 字符）
 * @param status      状态：ENABLED 可用 / DISABLED 停用（新建缺省 ENABLED，更新缺省保持原状态）
 * @param sortOrder   排序值（-9999–9999，缺省 0 / 更新保持原值）
 */
@Schema(description = "新建/更新会议室请求")
public record SaveMeetingRoomRequest(
        @Schema(description = "会议室名称（1–64 字符）", example = "3F 云杉会议室", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "会议室名称不能为空")
        @Size(max = 64, message = "会议室名称长度不能超过 64")
        String name,

        @Schema(description = "位置（1–128 字符）", example = "3F 东区 305", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "会议室位置不能为空")
        @Size(max = 128, message = "会议室位置长度不能超过 128")
        String location,

        @Schema(description = "容纳人数（1–500）", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "会议室容量不能为空")
        @Min(value = 1, message = "会议室容量必须在 1–500 之间")
        @Max(value = 500, message = "会议室容量必须在 1–500 之间")
        Integer capacity,

        @Schema(description = "设备说明（可选，≤255 字符）", example = "4K 电视、白板、视频会议")
        @Size(max = 255, message = "设备说明长度不能超过 255")
        String equipment,

        @Schema(description = "补充说明（可选，≤500 字符）", example = "适合部门例会与远程评审")
        @Size(max = 500, message = "会议室说明长度不能超过 500")
        String description,

        @Schema(description = "状态：ENABLED 可用 / DISABLED 停用", example = "ENABLED")
        @Size(max = 16, message = "会议室状态长度不能超过 16")
        String status,

        @Schema(description = "排序值（-9999–9999，越小越靠前）", example = "10")
        @Min(value = -9999, message = "排序值必须在 -9999–9999 之间")
        @Max(value = 9999, message = "排序值必须在 -9999–9999 之间")
        Integer sortOrder) {
}