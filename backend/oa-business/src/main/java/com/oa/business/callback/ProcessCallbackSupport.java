package com.oa.business.callback;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

import com.oa.business.leave.service.LeaveConstants;
import com.oa.workflow.service.WorkflowConstants;

/**
 * 审批回调公共工具：流程终态到业务状态的映射、配置匹配与时间/操作人归一化。
 */
final class ProcessCallbackSupport {

    private ProcessCallbackSupport() {
    }

    /**
     * 将流程终态映射为业务单据状态：COMPLETED → APPROVED，REJECTED → REJECTED，WITHDRAWN → WITHDRAWN；
     * 其他状态（如 RUNNING/APPROVED 中间态）返回 null，不触发业务回调。
     */
    static String resolveTargetStatus(String finalStatus) {
        if (finalStatus == null) {
            return null;
        }
        String normalized = finalStatus.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case WorkflowConstants.STATUS_COMPLETED -> LeaveConstants.STATUS_APPROVED;
            case WorkflowConstants.STATUS_REJECTED -> LeaveConstants.STATUS_REJECTED;
            case WorkflowConstants.STATUS_WITHDRAWN -> LeaveConstants.STATUS_WITHDRAWN;
            default -> null;
        };
    }

    static boolean isSupportedTargetStatus(String targetStatus) {
        return LeaveConstants.STATUS_APPROVED.equals(targetStatus)
                || LeaveConstants.STATUS_REJECTED.equals(targetStatus)
                || LeaveConstants.STATUS_WITHDRAWN.equals(targetStatus);
    }

    static boolean matches(String candidate, String expected) {
        if (candidate == null || expected == null) {
            return false;
        }
        return candidate.trim().equalsIgnoreCase(expected.trim());
    }

    static LocalDateTime resolveNow(Instant occurredAt) {
        return occurredAt == null
                ? LocalDateTime.now()
                : LocalDateTime.ofInstant(occurredAt, ZoneId.systemDefault());
    }

    static Long resolveOperator(Long operatorId, Long fallbackUserId) {
        return operatorId != null ? operatorId : fallbackUserId;
    }
}