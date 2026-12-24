package com.oa.business.procurement.support;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

/**
 * 采购/用印业务共用的文本、幂等键、状态与时间规范化工具。
 */
public final class ProcurementSupport {

    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");

    private ProcurementSupport() {
    }

    public static String normalizeRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        String trimmed = requestId.trim();
        if (!REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
            throw badRequest("幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线");
        }
        return trimmed;
    }

    public static String normalizeRequiredText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            throw badRequest(label + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw badRequest(label + "长度不能超过 " + maxLength);
        }
        return trimmed;
    }

    public static String normalizeOptionalText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw badRequest(label + "长度不能超过 " + maxLength);
        }
        return trimmed;
    }

    public static String normalizeOptionalEnum(
            String value, Set<String> allowed, String displayOrder, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(normalized)) {
            throw badRequest(label + "只支持 " + displayOrder);
        }
        return normalized;
    }

    public static String newHexSuffix() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
    }

    public static void requireOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
    }

    public static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toInstant();
    }

    public static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}