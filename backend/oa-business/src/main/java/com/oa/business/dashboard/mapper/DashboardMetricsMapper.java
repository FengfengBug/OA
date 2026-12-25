package com.oa.business.dashboard.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 数据看板聚合指标 Mapper（XML 实现，Task8.1）。
 *
 * <p>只读查询既有流程绑定、报销申请与考勤记录表，不新增表结构；数据范围过滤在 SQL 中完成。</p>
 */
@Mapper
public interface DashboardMetricsMapper {

    ApprovalSummaryRow selectApprovalSummary(
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("deptId") Long deptId,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds);

    List<ApprovalProcessRow> selectApprovalByProcess(
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("deptId") Long deptId,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds);

    List<ExpenseDeptRankRow> selectExpenseDeptRanking(
            @Param("fromTime") LocalDateTime fromTime,
            @Param("toTime") LocalDateTime toTime,
            @Param("deptId") Long deptId,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds);

    List<AttendanceDailyRow> selectAttendanceDaily(
            @Param("monthStart") LocalDate monthStart,
            @Param("nextMonthStart") LocalDate nextMonthStart,
            @Param("deptId") Long deptId,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds);
}