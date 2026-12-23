package com.oa.boot.dto.log;

import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 操作日志查询返回项。
 */
@Schema(description = "操作日志")
public record OperLogItem(
        @Schema(description = "日志 ID") Long id,
        @Schema(description = "操作人用户 ID") Long userId,
        @Schema(description = "操作人账号") String username,
        @Schema(description = "业务模块") String module,
        @Schema(description = "操作名称") String operation,
        @Schema(description = "操作类型") String operType,
        @Schema(description = "HTTP 方法") String requestMethod,
        @Schema(description = "请求路径") String requestUri,
        @Schema(description = "切点方法（全限定类名#方法名）") String javaMethod,
        @Schema(description = "脱敏后的请求参数 JSON") String requestParams,
        @Schema(description = "操作结果：1成功 0失败") Integer status,
        @Schema(description = "失败异常信息") String errorMsg,
        @Schema(description = "耗时（毫秒）") Long costMs,
        @Schema(description = "客户端 IP") String ip,
        @Schema(description = "客户端 User-Agent") String userAgent,
        @Schema(description = "操作时间") LocalDateTime operAt) {
}