package com.oa.boot.audit;

import java.time.LocalDateTime;

import com.oa.common.log.OperationType;
import com.oa.system.entity.SysOperLog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 操作日志记录服务：统一字段截断与默认值，写入失败只告警，不影响业务请求。
 */
@Service
public class OperLogService {

    public static final int STATUS_SUCCESS = 1;
    public static final int STATUS_FAILURE = 0;

    private static final Logger log = LoggerFactory.getLogger(OperLogService.class);

    private final AuditLogWriter writer;

    public OperLogService(AuditLogWriter writer) {
        this.writer = writer;
    }

    public void record(SysOperLog entry) {
        if (entry == null) {
            return;
        }
        String module = defaultText(entry.getModule(), "未分类", AuditValues.MODULE_MAX);
        String operation = defaultText(entry.getOperation(), "未知操作", AuditValues.OPERATION_MAX);
        try {
            entry.setModule(module);
            entry.setOperation(operation);
            entry.setUsername(AuditValues.blankToNull(entry.getUsername(), AuditValues.USERNAME_MAX));
            entry.setOperType(normalizeType(entry.getOperType()));
            entry.setRequestMethod(AuditValues.blankToNull(entry.getRequestMethod(),
                    AuditValues.REQUEST_METHOD_MAX));
            entry.setRequestUri(AuditValues.blankToNull(entry.getRequestUri(), AuditValues.REQUEST_URI_MAX));
            entry.setJavaMethod(defaultText(entry.getJavaMethod(), "unknown", AuditValues.JAVA_METHOD_MAX));
            entry.setRequestParams(entry.getRequestParams() == null
                    ? null
                    : AuditValues.truncate(entry.getRequestParams(), AuditValues.REQUEST_PARAMS_MAX));
            entry.setStatus(Integer.valueOf(STATUS_FAILURE).equals(entry.getStatus())
                    ? STATUS_FAILURE : STATUS_SUCCESS);
            entry.setErrorMsg(AuditValues.blankToNull(entry.getErrorMsg(), AuditValues.ERROR_MSG_MAX));
            entry.setCostMs(entry.getCostMs() == null || entry.getCostMs() < 0 ? 0L : entry.getCostMs());
            entry.setIp(AuditValues.blankToNull(entry.getIp(), AuditValues.IP_MAX));
            entry.setUserAgent(AuditValues.blankToNull(entry.getUserAgent(), AuditValues.USER_AGENT_MAX));
            if (entry.getOperAt() == null) {
                entry.setOperAt(LocalDateTime.now());
            }
            writer.insertOperLog(entry);
        } catch (RuntimeException ex) {
            log.warn("写入操作日志失败: module={}, operation={}", module, operation, ex);
        }
    }

    private String normalizeType(String operType) {
        if (operType == null || operType.isBlank()) {
            return OperationType.OTHER.name();
        }
        try {
            return OperationType.valueOf(operType.strip()).name();
        } catch (IllegalArgumentException ex) {
            return OperationType.OTHER.name();
        }
    }

    private String defaultText(String value, String defaultValue, int maxLength) {
        String text = AuditValues.blankToNull(value, maxLength);
        return text == null ? defaultValue : text;
    }
}