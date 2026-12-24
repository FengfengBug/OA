package com.oa.business.expense.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 报销业务配置，绑定 {@code oa.expense.*}。
 *
 * @param processDefinitionKey  报销流程定义 key，默认 {@code expenseFlow}
 * @param formKey               报销表单标识（写入流程变量 formKey），默认 {@code expenseForm}
 * @param businessType          业务类型（写入工作流业务绑定），默认 {@code expense}
 * @param financeRoleCode       财务审批人角色编码（金额大于阈值时解析），默认 {@code FINANCE}
 * @param financeThresholdAmount 财务会签金额阈值（元，严格大于该值进入财务会签），默认 5000.00
 * @param maxItems              单次报销最多明细条数，默认 50
 * @param maxInvoices           单次报销最多关联发票张数，默认 20
 * @param maxInvoiceSizeMb      单张发票最大体积（MB），默认 10
 * @param maxPendingInvoices    单用户未提交发票元数据最大数量，默认 50
 */
@ConfigurationProperties(prefix = "oa.expense")
public record ExpenseProperties(
        String processDefinitionKey,
        String formKey,
        String businessType,
        String financeRoleCode,
        BigDecimal financeThresholdAmount,
        Integer maxItems,
        Integer maxInvoices,
        Integer maxInvoiceSizeMb,
        Integer maxPendingInvoices) {

    public static final String DEFAULT_PROCESS_DEFINITION_KEY = "expenseFlow";
    public static final String DEFAULT_FORM_KEY = "expenseForm";
    public static final String DEFAULT_BUSINESS_TYPE = "expense";
    public static final String DEFAULT_FINANCE_ROLE_CODE = "FINANCE";
    public static final BigDecimal DEFAULT_FINANCE_THRESHOLD_AMOUNT = new BigDecimal("5000.00");
    public static final int DEFAULT_MAX_ITEMS = 50;
    public static final int DEFAULT_MAX_INVOICES = 20;
    public static final int DEFAULT_MAX_INVOICE_SIZE_MB = 10;
    public static final int DEFAULT_MAX_PENDING_INVOICES = 50;
    private static final Pattern ROLE_CODE_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");

    public ExpenseProperties {
        processDefinitionKey = normalizeKey(processDefinitionKey, DEFAULT_PROCESS_DEFINITION_KEY,
                "流程定义 key", 64);
        formKey = normalizeKey(formKey, DEFAULT_FORM_KEY, "表单标识 formKey", 128);
        businessType = normalizeKey(businessType, DEFAULT_BUSINESS_TYPE, "业务类型 businessType", 64);
        financeRoleCode = normalizeKey(financeRoleCode, DEFAULT_FINANCE_ROLE_CODE, "财务角色编码", 64);
        if (!ROLE_CODE_PATTERN.matcher(financeRoleCode).matches()) {
            throw new IllegalArgumentException("oa.expense.finance-role-code 必须以字母开头，仅包含字母、数字或下划线");
        }
        financeThresholdAmount = normalizeThreshold(financeThresholdAmount);
        maxItems = normalizeInt(maxItems, DEFAULT_MAX_ITEMS, 1, 50, "max-items");
        maxInvoices = normalizeInt(maxInvoices, DEFAULT_MAX_INVOICES, 1, 100, "max-invoices");
        maxInvoiceSizeMb = normalizeInt(maxInvoiceSizeMb, DEFAULT_MAX_INVOICE_SIZE_MB, 1, 10, "max-invoice-size-mb");
        maxPendingInvoices = normalizeInt(maxPendingInvoices, DEFAULT_MAX_PENDING_INVOICES, 1, 500,
                "max-pending-invoices");
    }

    /**
     * 单张发票最大字节数。
     */
    public long maxInvoiceSizeBytes() {
        return maxInvoiceSizeMb * 1024L * 1024L;
    }

    private static String normalizeKey(String value, String defaultValue, String label, int maxLength) {
        String normalized = value == null || value.isBlank() ? defaultValue : value.trim();
        if (normalized.length() > maxLength) {
            throw new IllegalArgumentException(label + "长度不能超过 " + maxLength);
        }
        return normalized;
    }

    private static BigDecimal normalizeThreshold(BigDecimal value) {
        BigDecimal normalized = value == null ? DEFAULT_FINANCE_THRESHOLD_AMOUNT : value;
        if (normalized.signum() < 0 || normalized.compareTo(new BigDecimal("9999999.99")) > 0) {
            throw new IllegalArgumentException("oa.expense.finance-threshold-amount 必须在 0~9999999.99 之间");
        }
        try {
            return normalized.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("oa.expense.finance-threshold-amount 最多保留两位小数");
        }
    }

    private static int normalizeInt(Integer value, int defaultValue, int min, int max, String name) {
        int resolved = value == null ? defaultValue : value;
        if (resolved < min || resolved > max) {
            throw new IllegalArgumentException("oa.expense." + name + " 必须在 " + min + "~" + max + " 之间");
        }
        return resolved;
    }
}