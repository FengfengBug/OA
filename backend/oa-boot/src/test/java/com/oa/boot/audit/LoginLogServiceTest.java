package com.oa.boot.audit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.oa.system.entity.SysLoginLog;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 登录日志服务单元测试：字段归一化、截断与失败隔离。
 */
class LoginLogServiceTest {

    private final AuditLogWriter writer = mock(AuditLogWriter.class);
    private final LoginLogService service = new LoginLogService(writer);

    @Test
    void recordSuccessTruncatesOversizedFieldsAndSetsSuccessStatus() {
        String longUsername = "u".repeat(80);
        String longIp = "i".repeat(60);
        String longAgent = "a".repeat(600);

        service.recordSuccess(7L, longUsername, longIp, longAgent);

        ArgumentCaptor<SysLoginLog> captor = ArgumentCaptor.forClass(SysLoginLog.class);
        verify(writer).insertLoginLog(captor.capture());
        SysLoginLog entry = captor.getValue();
        assertEquals(7L, entry.getUserId());
        assertEquals(64, entry.getUsername().length());
        assertEquals(45, entry.getIp().length());
        assertEquals(500, entry.getUserAgent().length());
        assertEquals(1, entry.getStatus());
        assertEquals(LoginLogService.SUCCESS_MESSAGE, entry.getMessage());
        assertNotNull(entry.getLoginAt());
    }

    @Test
    void recordFailureStoresZeroStatusAndMessage() {
        service.recordFailure(7L, "alice", "127.0.0.1", "UA", "用户名或密码错误");

        ArgumentCaptor<SysLoginLog> captor = ArgumentCaptor.forClass(SysLoginLog.class);
        verify(writer).insertLoginLog(captor.capture());
        SysLoginLog entry = captor.getValue();
        assertEquals(7L, entry.getUserId());
        assertEquals("alice", entry.getUsername());
        assertEquals(0, entry.getStatus());
        assertEquals("127.0.0.1", entry.getIp());
        assertEquals("UA", entry.getUserAgent());
        assertEquals("用户名或密码错误", entry.getMessage());
    }

    @Test
    void writerFailureIsSwallowed() {
        doThrow(new RuntimeException("database down")).when(writer).insertLoginLog(any());

        assertDoesNotThrow(() -> service.recordSuccess(7L, "alice", "127.0.0.1", "UA"));
    }
}