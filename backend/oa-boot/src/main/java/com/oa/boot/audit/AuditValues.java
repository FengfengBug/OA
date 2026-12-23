package com.oa.boot.audit;

/**
 * 审计日志字段长度与安全截断工具。
 */
public final class AuditValues {

    public static final int USERNAME_MAX = 64;
    public static final int IP_MAX = 45;
    public static final int USER_AGENT_MAX = 500;
    public static final int MESSAGE_MAX = 500;
    public static final int MODULE_MAX = 64;
    public static final int OPERATION_MAX = 128;
    public static final int REQUEST_METHOD_MAX = 10;
    public static final int REQUEST_URI_MAX = 500;
    public static final int JAVA_METHOD_MAX = 255;
    public static final int REQUEST_PARAMS_MAX = 4000;
    public static final int ERROR_MSG_MAX = 1000;

    private AuditValues() {
    }

    /**
     * 去除首尾空白并按数据库列宽截断；超长时保留 3 个字符的省略标记。
     */
    public static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        if (text.length() <= maxLength) {
            return text;
        }
        if (maxLength <= 3) {
            return text.substring(0, maxLength);
        }
        return text.substring(0, maxLength - 3) + "...";
    }

    /**
     * 空白字符串归一化为 {@code null}，否则按列宽截断。
     */
    public static String blankToNull(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return truncate(value, maxLength);
    }
}