package com.oa.boot.dto.announcement;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新建/编辑公告草稿请求（Task7.1）。
 *
 * @param title    公告标题（1–150 字符）
 * @param category 分类：NOTICE/POLICY/ACTIVITY/SYSTEM
 * @param priority 优先级：NORMAL/IMPORTANT/URGENT（缺省 NORMAL）
 * @param pinned   是否置顶（缺省 false）
 * @param summary  摘要（可选，最多 255 字符）
 * @param content  正文（纯文本，1–20000 字符）
 */
@Schema(description = "新建/编辑公告草稿请求")
public record SaveAnnouncementRequest(
        @Schema(description = "公告标题（1–150 字符）", example = "关于元旦放假安排的通知",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "公告标题不能为空")
        @Size(max = 150, message = "公告标题长度不能超过 150")
        String title,

        @Schema(description = "公告分类：NOTICE 通知 / POLICY 制度 / ACTIVITY 活动 / SYSTEM 系统",
                example = "NOTICE", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "公告分类不能为空")
        @Size(max = 16, message = "公告分类长度不能超过 16")
        String category,

        @Schema(description = "优先级：NORMAL 普通 / IMPORTANT 重要 / URGENT 紧急（缺省 NORMAL）", example = "IMPORTANT")
        @Size(max = 16, message = "公告优先级长度不能超过 16")
        String priority,

        @Schema(description = "是否置顶（缺省 false）", example = "true")
        Boolean pinned,

        @Schema(description = "公告摘要（可选，最多 255 字符）", example = "元旦放假时间为 1 月 1 日至 1 月 3 日")
        @Size(max = 255, message = "公告摘要长度不能超过 255")
        String summary,

        @Schema(description = "公告正文（纯文本，1–20000 字符）", example = "各部门：\n元旦放假时间为 1 月 1 日至 1 月 3 日，请提前安排值班。",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "公告正文不能为空")
        @Size(max = 20000, message = "公告正文长度不能超过 20000")
        String content) {
}