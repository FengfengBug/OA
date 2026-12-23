package com.oa.boot.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.boot.dto.log.LoginLogItem;
import com.oa.boot.dto.log.OperLogItem;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.system.entity.SysLoginLog;
import com.oa.system.entity.SysOperLog;
import com.oa.system.mapper.SysLoginLogMapper;
import com.oa.system.mapper.SysOperLogMapper;

import org.springframework.stereotype.Service;

/**
 * 登录日志与操作日志分页查询服务。
 *
 * <p>日志查询只读，不做数据权限过滤；访问入口由按钮权限 {@code system:log:list} 保护。
 * 结果按时间倒序、ID 倒序排列，页码与每页条数在服务层再次做边界保护。</p>
 */
@Service
public class LogQueryService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private final SysLoginLogMapper loginLogMapper;
    private final SysOperLogMapper operLogMapper;

    public LogQueryService(SysLoginLogMapper loginLogMapper, SysOperLogMapper operLogMapper) {
        this.loginLogMapper = loginLogMapper;
        this.operLogMapper = operLogMapper;
    }

    public PageResult<LoginLogItem> pageLoginLogs(int page, int size, String username, Integer status,
            LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeUsername = trimToNull(username);

        LambdaQueryWrapper<SysLoginLog> wrapper = Wrappers.lambdaQuery(SysLoginLog.class)
                .like(safeUsername != null, SysLoginLog::getUsername, safeUsername)
                .eq(status != null, SysLoginLog::getStatus, status)
                .ge(startDate != null, SysLoginLog::getLoginAt, startDate == null ? null : startDate.atStartOfDay())
                .lt(endDate != null, SysLoginLog::getLoginAt,
                        endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                .orderByDesc(SysLoginLog::getLoginAt)
                .orderByDesc(SysLoginLog::getId);
        IPage<SysLoginLog> result = loginLogMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<LoginLogItem> records = result.getRecords() == null
                ? List.of()
                : result.getRecords().stream().map(this::toLoginLogItem).toList();
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    public PageResult<OperLogItem> pageOperLogs(int page, int size, String username, String module,
            String operType, Integer status, LocalDate startDate, LocalDate endDate) {
        validateDateRange(startDate, endDate);
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeUsername = trimToNull(username);
        String safeModule = trimToNull(module);
        String safeType = trimToNull(operType);
        if (safeType != null) {
            safeType = safeType.toUpperCase(Locale.ROOT);
        }

        LambdaQueryWrapper<SysOperLog> wrapper = Wrappers.lambdaQuery(SysOperLog.class)
                .like(safeUsername != null, SysOperLog::getUsername, safeUsername)
                .like(safeModule != null, SysOperLog::getModule, safeModule)
                .eq(safeType != null, SysOperLog::getOperType, safeType)
                .eq(status != null, SysOperLog::getStatus, status)
                .ge(startDate != null, SysOperLog::getOperAt, startDate == null ? null : startDate.atStartOfDay())
                .lt(endDate != null, SysOperLog::getOperAt,
                        endDate == null ? null : endDate.plusDays(1).atStartOfDay())
                .orderByDesc(SysOperLog::getOperAt)
                .orderByDesc(SysOperLog::getId);
        IPage<SysOperLog> result = operLogMapper.selectPage(new Page<>(safePage, safeSize), wrapper);
        List<OperLogItem> records = result.getRecords() == null
                ? List.of()
                : result.getRecords().stream().map(this::toOperLogItem).toList();
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    private LoginLogItem toLoginLogItem(SysLoginLog entity) {
        return new LoginLogItem(
                entity.getId(),
                entity.getUserId(),
                entity.getUsername(),
                entity.getStatus(),
                entity.getIp(),
                entity.getUserAgent(),
                entity.getMessage(),
                entity.getLoginAt());
    }

    private OperLogItem toOperLogItem(SysOperLog entity) {
        return new OperLogItem(
                entity.getId(),
                entity.getUserId(),
                entity.getUsername(),
                entity.getModule(),
                entity.getOperation(),
                entity.getOperType(),
                entity.getRequestMethod(),
                entity.getRequestUri(),
                entity.getJavaMethod(),
                entity.getRequestParams(),
                entity.getStatus(),
                entity.getErrorMsg(),
                entity.getCostMs(),
                entity.getIp(),
                entity.getUserAgent(),
                entity.getOperAt());
    }

    private void validateDateRange(LocalDate startDate, LocalDate endDate) {
        if (startDate != null && endDate != null && startDate.isAfter(endDate)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
    }

    private long normalizePage(int page) {
        return page < 1 ? 1L : page;
    }

    private long normalizeSize(int size) {
        if (size < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}