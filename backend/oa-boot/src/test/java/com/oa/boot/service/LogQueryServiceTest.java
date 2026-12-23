package com.oa.boot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.system.mapper.SysLoginLogMapper;
import com.oa.system.mapper.SysOperLogMapper;

import org.junit.jupiter.api.Test;

/**
 * 日志查询服务单元测试：日期范围校验与分页边界。
 */
class LogQueryServiceTest {

    private final SysLoginLogMapper loginLogMapper = mock(SysLoginLogMapper.class);
    private final SysOperLogMapper operLogMapper = mock(SysOperLogMapper.class);
    private final LogQueryService service = new LogQueryService(loginLogMapper, operLogMapper);

    @Test
    void loginLogQueryRejectsStartDateAfterEndDate() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.pageLoginLogs(1, 20, null, null,
                        LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 23)));

        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertEquals("开始日期不能晚于结束日期", ex.getMessage());
    }

    @Test
    void operLogQueryRejectsStartDateAfterEndDate() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.pageOperLogs(1, 20, null, null, null, null,
                        LocalDate.of(2026, 12, 24), LocalDate.of(2026, 12, 23)));

        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertEquals("开始日期不能晚于结束日期", ex.getMessage());
    }
}