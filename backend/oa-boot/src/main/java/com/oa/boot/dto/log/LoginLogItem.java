package com.oa.boot.dto.log;

import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 登录日志查询返回项。
 */
@Schema(description = "登录日志")
public record LoginLogItem(
        @Schema(description = "日志 ID") Long id,
        @Schema(description = "用户 ID（账号不存在时为空）") Long userId,
        @Schema(description = "登录账号") String username,
        @Schema(description = "登录结果：1成功 0失败") Integer status,
        @Schema(description = "客户端 IP") String ip,
        @Schema(description = "客户端 User-Agent") String userAgent,
        @Schema(description = "结果说明") String message,
        @Schema(description = "登录时间") LocalDateTime loginAt) {
}