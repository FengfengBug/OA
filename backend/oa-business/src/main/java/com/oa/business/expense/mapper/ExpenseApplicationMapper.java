package com.oa.business.expense.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.expense.entity.ExpenseApplication;
import com.oa.common.datascope.DataPermission;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 报销申请主表 Mapper（自定义 SQL 位于 {@code mapper/expense/ExpenseApplicationMapper.xml}）。
 */
public interface ExpenseApplicationMapper extends BaseMapper<ExpenseApplication> {

    /**
     * 数据权限分页查询（SELF 仅本人创建 / DEPT 本部门 / DEPT_AND_CHILD 本部门及下级 / ALL 全公司）。
     */
    @DataPermission(table = "biz_expense_apply")
    IPage<ExpenseApplication> selectScopedPage(
            Page<ExpenseApplication> page,
            @Param("status") String status,
            @Param("paymentStatus") String paymentStatus,
            @Param("keyword") String keyword);

    /**
     * 按数据权限查询单条报销申请；不可见时返回 null（调用方按 404 处理，避免泄露存在性）。
     */
    @DataPermission(table = "biz_expense_apply")
    ExpenseApplication selectScopedById(@Param("id") Long id);

    /**
     * 按创建人与提交幂等键查询已有申请（用于提交幂等重放，内部查询不加数据权限）。
     */
    @Select("""
            SELECT *
            FROM biz_expense_apply
            WHERE created_by = #{requesterId}
              AND request_id = #{requestId}
              AND deleted = 0
            LIMIT 1
            """)
    ExpenseApplication selectByRequesterAndRequestId(
            @Param("requesterId") Long requesterId,
            @Param("requestId") String requestId);

    /**
     * 审批回调终态更新：仅当报销单仍为 RUNNING 且匹配流程实例时更新为终态
     * （APPROVED/REJECTED/WITHDRAWN），返回 0 表示记录不存在或已处理（幂等忽略）。
     */
    @Update("""
            UPDATE biz_expense_apply
            SET status = #{status},
                updated_by = #{operatorId},
                updated_at = #{now}
            WHERE apply_no = #{applyNo}
              AND process_instance_id = #{processInstanceId}
              AND status = 'RUNNING'
              AND deleted = 0
            """)
    int finishRunning(
            @Param("applyNo") String applyNo,
            @Param("processInstanceId") String processInstanceId,
            @Param("status") String status,
            @Param("operatorId") Long operatorId,
            @Param("now") LocalDateTime now);
}