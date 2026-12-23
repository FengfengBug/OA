package com.oa.boot.audit;

import com.oa.system.entity.SysLoginLog;
import com.oa.system.entity.SysOperLog;
import com.oa.system.mapper.SysLoginLogMapper;
import com.oa.system.mapper.SysOperLogMapper;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计日志持久化写入器。
 *
 * <p>独立开启新事务（{@code REQUIRES_NEW}），保证业务事务回滚时审计记录仍可保留，
 * 也避免业务事务因日志写入失败被标记为回滚；调用方负责吞掉并记录写入异常。</p>
 */
@Component
public class AuditLogWriter {

    private final SysLoginLogMapper loginLogMapper;
    private final SysOperLogMapper operLogMapper;

    public AuditLogWriter(SysLoginLogMapper loginLogMapper, SysOperLogMapper operLogMapper) {
        this.loginLogMapper = loginLogMapper;
        this.operLogMapper = operLogMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertLoginLog(SysLoginLog entry) {
        loginLogMapper.insert(entry);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertOperLog(SysOperLog entry) {
        operLogMapper.insert(entry);
    }
}