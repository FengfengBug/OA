package com.oa.business.procurement.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 用印申请业务配置，绑定 {@code oa.seal.*}。
 *
 * @param processDefinitionKey 用印流程定义 key，默认 {@code sealFlow}
 * @param formKey              用印表单标识（写入流程变量 formKey），默认 {@code sealForm}
 * @param businessType         业务类型（写入工作流业务绑定），默认 {@code seal}
 * @param financeRoleCode      财务会签角色编码（多实例会签审批人集合），默认 {@code FINANCE}
 * @param gmRoleCode           总经理角色编码（涉及金额大于阈值时追加总经理审批），默认 {@code GM}
 * @param highAmountThreshold  大额用印阈值（元，合同金额严格大于该值进入总经理审批），默认 50000.00
 * @param minCountersignUsers  财务会签最少有效审批人数，默认 2
 * @param maxCountersignUsers  财务会签最多审批人数（超出时按用户 ID 升序取前 N 人），默认 20
 * @param maxCopies            单次用印最多份数，默认 100
 */
@ConfigurationProperties(prefix = "oa.seal")
public record SealProperties(
        String processDefinitionKey,
        String formKey,
        String businessType,
        String financeRoleCode,
        String gmRoleCode,
        BigDecimal highAmountThreshold,
        Integer minCountersignUsers,
        Integer maxCountersignUsers,
        Integer maxCopies) {

    public static final String DEFAULT_PROCESS_DEFINITION_KEY = "sealFlow";
    public static final String DEFAULT_FORM_KEY = "sealForm";
    public static final String DEFAULT_BUSINESS_TYPE = "seal";
    public static final String DEFAULT_FINANCE_ROLE_CODE = "FINANCE";
    public static final String DEFAULT_GM_ROLE_CODE = "GM";
    public static final BigDecimal DEFAULT_HIGH_AMOUNT_THRESHOLD = new BigDecimal("50000.00");
    public static final int DEFAULT_MIN_COUNTERSIGN_USERS = 2;
    public static final int DEFAULT_MAX_COUNTERSIGN_USERS = 20;
    public static final int DEFAULT_MAX_COPIES = 100;
    private static final Pattern ROLE_CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    public SealProperties {
        processDefinitionKey = normalizeKey(processDefinitionKey, DEFAULT_PROCESS_DEFINITION_KEY,
                "流程定义 key", 64);
        formKey = normalizeKey(formKey, DEFAULT_FORM_KEY, "表单标识 formKey", 128);
        businessType = normalizeKey(businessType, DEFAULT_BUSINESS_TYPE, "业务类型 businessType", 64);
        financeRoleCode = normalizeRoleCode(financeRoleCode, DEFAULT_FINANCE_ROLE_CODE, "finance-role-code");
        gmRoleCode = normalizeRoleCode(gmRoleCode, DEFAULT_GM_ROLE_CODE, "gm-role-code");
        highAmountThreshold = normalizeThreshold(highAmountThreshold);
        minCountersignUsers = normalizeInt(minCountersignUsers, DEFAULT_MIN_COUNTERSIGN_USERS, 1, 20,
                "min-countersign-users");
        maxCountersignUsers = normalizeInt(maxCountersignUsers, DEFAULT_MAX_COUNTERSIGN_USERS, 1, 20,
                "max-countersign-users");
        if (minCountersignUsers > maxCountersignUsers) {
            throw new IllegalArgumentException("oa.seal.min-countersign-users 不能大于 max-countersign-users");
        }
        maxCopies = normalizeInt(maxCopies, DEFAULT_MAX_COPIES, 1, 100, "max-copies");
    }

    private static String normalizeKey(String value, String defaultValue, String label, int maxLength) {
        String normalized = value == null || value.isBlank() ? defaultValue : value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength);
        }
        return normalized;
    }

    private static String normalizeRoleCode(String value, String defaultValue, String name) {
        String normalized = normalizeKey(value, defaultValue, "角色编码", 64);
        if (!ROLE_CODE_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("oa.seal." + name + " 必须以字母开头，仅包含字母、数字或下划线");
        }
        return normalized;
    }

    private static BigDecimal normalizeThreshold(BigDecimal value) {
        BigDecimal normalized = value == null ? DEFAULT_HIGH_AMOUNT_THRESHOLD : value;
        if (normalized.signum() < 0 || normalized.compareTo(new BigDecimal("9999999.99")) > 0) {
            throw new IllegalArgumentException("oa.seal.high-amount-threshold 必须在 0~9999999.99 之间");
        }
        try {
            return normalized.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("oa.seal.high-amount-threshold 最多保留两位小数");
        }
    }

    private static int normalizeInt(Integer value, int defaultValue, int min, int max, String name) {
        int resolved = value == null ? defaultValue : value;
        if (resolved < min || resolved > max) {
            throw new IllegalArgumentException("oa.seal." + name + " 必须在 " + min + "~" + max + " 之间");
        }
        return resolved;
    }
}