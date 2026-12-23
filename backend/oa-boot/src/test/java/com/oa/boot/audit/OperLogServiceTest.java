package com.oa.boot.audit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.oa.system.entity.SysOperLog;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 操作日志服务单元测试：默认值、字段截断与写入失败隔离。
 */
class OperLogServiceTest {

    private final AuditLogWriter writer = mock(AuditLogWriter.class);
    private final OperLogService service = new OperLogService(writer);

    @Test
    void recordNormalizesDefaultsAndTruncatesFields() {
        SysOperLog entry = new SysOperLog();
        entry.setModule("  ");
        entry.setOperation("o".repeat(200));
        entry.setOperType("not-a-real-type");
        entry.setUsername("u".repeat(80));
        entry.setJavaMethod(" ");
        entry.setRequestParams("p".repeat(5000));
        entry.setErrorMsg("e".repeat(1500));
        entry.setCostMs(-5L);
        entry.setIp("i".repeat(60));
        entry.setUserAgent("a".repeat(600));
        entry.setRequestUri("r".repeat(600));

        service.record(entry);

        ArgumentCaptor<SysOperLog> captor = ArgumentCaptor.forClass(SysOperLog.class);
        verify(writer).insertOperLog(captor.capture());
        SysOperLog saved = captor.getValue();
        assertEquals("未分类", saved.getModule());
        assertEquals(128, saved.getOperation().length());
        assertTrue(saved.getOperation().endsWith("..."));
        assertEquals("OTHER", saved.getOperType());
        assertEquals(64, saved.getUsername().length());
        assertEquals("unknown", saved.getJavaMethod());
        assertEquals(4000, saved.getRequestParams().length());
        assertEquals(1000, saved.getErrorMsg().length());
        assertEquals(0L, saved.getCostMs());
        assertEquals(45, saved.getIp().length());
        assertEquals(500, saved.getUserAgent().length());
        assertEquals(500, saved.getRequestUri().length());
        assertEquals(1, saved.getStatus());
        assertNotNull(saved.getOperAt());
    }

    @Test
    void recordKeepsFailureStatusAndErrorButBlankErrorMessageBecomesNull() {
        SysOperLog entry = new SysOperLog();
        entry.setModule("认证管理");
        entry.setOperation("刷新令牌");
        entry.setOperType("REFRESH");
        entry.setStatus(0);
        entry.setErrorMsg("   ");
        entry.setCostMs(12L);

        service.record(entry);

        ArgumentCaptor<SysOperLog> captor = ArgumentCaptor.forClass(SysOperLog.class);
        verify(writer).insertOperLog(captor.capture());
        SysOperLog saved = captor.getValue();
        assertEquals(0, saved.getStatus());
        assertNull(saved.getErrorMsg());
        assertEquals(12L, saved.getCostMs());
    }

    @Test
    void writerFailureIsSwallowed() {
        doThrow(new RuntimeException("database down")).when(writer).insertOperLog(any());
        SysOperLog entry = new SysOperLog();
        entry.setModule("系统菜单");
        entry.setOperation("查询菜单");

        assertDoesNotThrow(() -> service.record(entry));
    }
}