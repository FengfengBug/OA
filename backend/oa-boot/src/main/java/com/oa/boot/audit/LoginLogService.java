package com.oa.boot.audit;

import java.time.LocalDateTime;

import com.oa.system.entity.SysLoginLog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 登录日志记录服务：登录成功/失败均落库，写入失败只告警，不影响登录流程。
 */
@Service
public class LoginLogService {

    public static final int STATUS_SUCCESS = 1;
    public static final int STATUS_FAILURE = 0;
    public static final String SUCCESS_MESSAGE = "登录成功";

    private static final Logger log = LoggerFactory.getLogger(LoginLogService.class);

    private final AuditLogWriter writer;

    public LoginLogService(AuditLogWriter writer) {
        this.writer = writer;
    }

    public void recordSuccess(Long userId, String username, String ip, String userAgent) {
        record(userId, username, STATUS_SUCCESS, ip, userAgent, SUCCESS_MESSAGE);
    }

    public void recordFailure(Long userId, String username, String ip, String userAgent, String message) {
        record(userId, username, STATUS_FAILURE, ip, userAgent, message);
    }

    private void record(Long userId, String username, int status, String ip, String userAgent, String message) {
        String safeUsername = username == null ? "" : AuditValues.truncate(username, AuditValues.USERNAME_MAX);
        try {
            SysLoginLog entry = new SysLoginLog();
            entry.setUserId(userId);
            entry.setUsername(safeUsername);
            entry.setStatus(status);
            entry.setIp(AuditValues.blankToNull(ip, AuditValues.IP_MAX));
            entry.setUserAgent(AuditValues.blankToNull(userAgent, AuditValues.USER_AGENT_MAX));
            entry.setMessage(AuditValues.blankToNull(message, AuditValues.MESSAGE_MAX));
            entry.setLoginAt(LocalDateTime.now());
            writer.insertLoginLog(entry);
        } catch (RuntimeException ex) {
            log.warn("写入登录日志失败: username={}, status={}", safeUsername, status, ex);
        }
    }
}