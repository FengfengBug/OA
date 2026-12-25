package com.oa.business.attendance.mapper;

import java.time.LocalDate;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.attendance.entity.AttendanceRecord;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 考勤记录与年假统计 Mapper（XML 实现，Task7.3）。
 */
@Mapper
public interface AttendanceRecordMapper extends BaseMapper<AttendanceRecord> {

    AttendanceEmployeeRow selectActiveEmployee(@Param("userId") Long userId);

    List<AttendanceEmployeeRow> selectScopedEmployees(
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId,
            @Param("keyword") String keyword);

    int countScopedEmployees(
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId);

    AttendanceRecord selectByUserAndDate(
            @Param("userId") Long userId,
            @Param("attendanceDate") LocalDate attendanceDate);

    int updateCheckOut(
            @Param("userId") Long userId,
            @Param("attendanceDate") LocalDate attendanceDate,
            @Param("checkOutTime") java.time.LocalDateTime checkOutTime,
            @Param("status") String status,
            @Param("lateMinutes") int lateMinutes,
            @Param("earlyLeaveMinutes") int earlyLeaveMinutes,
            @Param("workMinutes") int workMinutes,
            @Param("updatedBy") Long updatedBy);

    int upsertManualRecord(AttendanceRecord record);

    List<AttendanceRecord> selectMonthRecordsForUser(
            @Param("userId") Long userId,
            @Param("monthStart") LocalDate monthStart,
            @Param("nextMonthStart") LocalDate nextMonthStart);

    Page<AttendanceRecord> selectRecordPage(
            Page<AttendanceRecord> page,
            @Param("monthStart") LocalDate monthStart,
            @Param("nextMonthStart") LocalDate nextMonthStart,
            @Param("userId") Long userId,
            @Param("status") String status,
            @Param("keyword") String keyword,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId);

    AttendanceSummaryRow selectSummaryForUser(
            @Param("userId") Long userId,
            @Param("monthStart") LocalDate monthStart,
            @Param("nextMonthStart") LocalDate nextMonthStart);

    AttendanceSummaryRow selectSummaryInScope(
            @Param("monthStart") LocalDate monthStart,
            @Param("nextMonthStart") LocalDate nextMonthStart,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId);

    List<AnnualLeaveApplicationRow> selectAnnualApplications(
            @Param("userId") Long userId,
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd);

    Page<AnnualLeaveStatEntityRow> selectAnnualLeaveStatsPage(
            Page<AnnualLeaveStatEntityRow> page,
            @Param("year") int year,
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd,
            @Param("defaultDays") java.math.BigDecimal defaultDays,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId,
            @Param("keyword") String keyword);

    AnnualLeaveSummaryEntityRow selectAnnualLeaveStatsSummary(
            @Param("year") int year,
            @Param("yearStart") LocalDate yearStart,
            @Param("yearEnd") LocalDate yearEnd,
            @Param("defaultDays") java.math.BigDecimal defaultDays,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("deptId") Long deptId,
            @Param("keyword") String keyword);
}