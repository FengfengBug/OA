package com.oa.business.leave.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.leave.entity.LeaveApplication;
import com.oa.common.datascope.DataPermission;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 请假申请主表 Mapper（自定义 SQL 位于 {@code mapper/leave/LeaveApplicationMapper.xml}）。
 */
public interface LeaveApplicationMapper extends BaseMapper<LeaveApplication> {

    /**
     * 数据权限分页查询（SELF 仅本人创建 / DEPT 本部门 / DEPT_AND_CHILD 本部门及下级 / ALL 全公司）。
     */
    @DataPermission(table = "biz_leave_apply")
    IPage<LeaveApplication> selectScopedPage(
            Page<LeaveApplication> page,
            @Param("status") String status,
            @Param("leaveType") String leaveType,
            @Param("keyword") String keyword);

    /**
     * 按数据权限查询单条请假申请；不可见时返回 null（调用方按 404 处理，避免泄露存在性）。
     */
    @DataPermission(table = "biz_leave_apply")
    LeaveApplication selectScopedById(@Param("id") Long id);

    /**
     * 按创建人与提交幂等键查询已有申请（用于提交幂等重放，内部查询不加数据权限）。
     */
    @Select("""
            SELECT *
            FROM biz_leave_apply
            WHERE created_by = #{requesterId}
              AND request_id = #{requestId}
              AND deleted = 0
            LIMIT 1
            """)
    LeaveApplication selectByRequesterAndRequestId(
            @Param("requesterId") Long requesterId,
            @Param("requestId") String requestId);

    /**
     * 原子办理销假：仅审批通过（APPROVED）且属于申请人的未删除记录更新为 CLOSED。
     */
    @Update("""
            UPDATE biz_leave_apply
            SET status = 'CLOSED',
                actual_end_date = #{actualEndDate},
                actual_end_period = #{actualEndPeriod},
                cancelled_days = #{cancelledDays},
                cancel_reason = #{cancelReason},
                cancelled_at = #{now},
                cancelled_by = #{applicantId},
                updated_by = #{applicantId},
                updated_at = #{now}
            WHERE id = #{id}
              AND applicant_id = #{applicantId}
              AND status = 'APPROVED'
              AND deleted = 0
            """)
    int closeApproved(
            @Param("id") Long id,
            @Param("applicantId") Long applicantId,
            @Param("actualEndDate") LocalDate actualEndDate,
            @Param("actualEndPeriod") String actualEndPeriod,
            @Param("cancelledDays") BigDecimal cancelledDays,
            @Param("cancelReason") String cancelReason,
            @Param("now") LocalDateTime now);

    /**
     * 按业务单号与流程实例查询请假申请（审批回调使用，不加数据权限过滤）。
     */
    @Select("""
            SELECT *
            FROM biz_leave_apply
            WHERE apply_no = #{applyNo}
              AND process_instance_id = #{processInstanceId}
              AND deleted = 0
            LIMIT 1
            """)
    LeaveApplication selectByApplyNoAndProcessInstanceId(
            @Param("applyNo") String applyNo,
            @Param("processInstanceId") String processInstanceId);

    /**
     * 审批回调终态更新：仅当申请仍为 RUNNING 且匹配流程实例时更新为终态（审批通过/驳回/撤回），
     * 返回 0 表示记录不存在或已处理（幂等忽略）。
     */
    @Update("""
            UPDATE biz_leave_apply
            SET status = #{status},
                updated_by = #{operatorId},
                updated_at = #{now}
            WHERE id = #{id}
              AND process_instance_id = #{processInstanceId}
              AND status = 'RUNNING'
              AND deleted = 0
            """)
    int finishRunning(
            @Param("id") Long id,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("operatorId") Long operatorId,
            @Param("now") LocalDateTime now);
}