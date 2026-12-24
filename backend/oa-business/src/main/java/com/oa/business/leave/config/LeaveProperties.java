package com.oa.business.leave.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 请假业务配置，绑定 {@code oa.leave.*}。
 *
 * @param processDefinitionKey 请假流程定义 key，默认 {@code leaveFlow}
 * @param formKey              请假表单标识（写入流程变量 formKey），默认 {@code leaveForm}
 * @param businessType         业务类型（写入工作流业务绑定），默认 {@code leave}
 * @param gmRoleCode           总经理角色编码（3 天以上请假需解析有效审批人），默认 {@code GM}
 * @param annualDefaultDays    年假默认年度额度（天），用户首次申请年假时惰性初始化，默认 5.0
 * @param maxApplyDays         单次申请最大请假天数，默认 60
 * @param maxCalendarSpanDays  单次申请最大自然日跨度，默认 92
 */
@ConfigurationProperties(prefix = "oa.leave")
public record LeaveProperties(
        String processDefinitionKey,
        String formKey,
        String businessType,
        String gmRoleCode,
        BigDecimal annualDefaultDays,
        Integer maxApplyDays,
        Integer maxCalendarSpanDays) {

    public static final String DEFAULT_PROCESS_DEFINITION_KEY = "leaveFlow";
    public static final String DEFAULT_FORM_KEY = "leaveForm";
    public static final String DEFAULT_BUSINESS_TYPE = "leave";
    public static final String DEFAULT_GM_ROLE_CODE = "GM";
    public static final BigDecimal DEFAULT_ANNUAL_DAYS = new BigDecimal("5.0");
    public static final int DEFAULT_MAX_APPLY_DAYS = 60;
    public static final int DEFAULT_MAX_CALENDAR_SPAN_DAYS = 92;
    private static final Pattern ROLE_CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    public LeaveProperties {
        processDefinitionKey = normalizeKey(processDefinitionKey, DEFAULT_PROCESS_DEFINITION_KEY,
                "流程定义 key", 64);
        formKey = normalizeKey(formKey, DEFAULT_FORM_KEY, "表单标识 formKey", 128);
        businessType = normalizeKey(businessType, DEFAULT_BUSINESS_TYPE, "业务类型 businessType", 64);
        gmRoleCode = normalizeKey(gmRoleCode, DEFAULT_GM_ROLE_CODE, "总经理角色编码", 64);
        if (!ROLE_CODE_PATTERN.matcher(gmRoleCode).matches()) {
            throw new IllegalArgumentException("oa.leave.gm-role-code 必须以字母开头，仅包含字母、数字或下划线");
        }
        annualDefaultDays = normalizeDays(annualDefaultDays);
        maxApplyDays = maxApplyDays == null ? DEFAULT_MAX_APPLY_DAYS : maxApplyDays;
        if (maxApplyDays < 1 || maxApplyDays > 60) {
            throw new IllegalArgumentException("oa.leave.max-apply-days 必须在 1~60 之间");
        }
        if (annualDefaultDays.compareTo(BigDecimal.valueOf(maxApplyDays)) > 0) {
            throw new IllegalArgumentException("oa.leave.annual-default-days 不能大于 oa.leave.max-apply-days");
        }
        maxCalendarSpanDays = maxCalendarSpanDays == null ? DEFAULT_MAX_CALENDAR_SPAN_DAYS : maxCalendarSpanDays;
        if (maxCalendarSpanDays < maxApplyDays || maxCalendarSpanDays > 366) {
            throw new IllegalArgumentException(
                    "oa.leave.max-calendar-span-days 必须在 " + maxApplyDays + "~366 之间");
        }
    }

    private static String normalizeKey(String value, String defaultValue, String label, int maxLength) {
        String normalized = value == null || value.isBlank() ? defaultValue : value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength);
        }
        return normalized;
    }

    private static BigDecimal normalizeDays(BigDecimal value) {
        BigDecimal normalized = value == null ? DEFAULT_ANNUAL_DAYS : value;
        if (normalized.signum() < 0 || normalized.compareTo(new BigDecimal("60.0")) > 0) {
            throw new IllegalArgumentException("oa.leave.annual-default-days 必须在 0~60 之间");
        }
        return normalized.setScale(1, RoundingMode.UNNECESSARY);
    }
}