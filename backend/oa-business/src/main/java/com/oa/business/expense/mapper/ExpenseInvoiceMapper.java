package com.oa.business.expense.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.business.expense.entity.ExpenseInvoice;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 报销发票元数据 Mapper（Task5.3）。
 */
public interface ExpenseInvoiceMapper extends BaseMapper<ExpenseInvoice> {

    /**
     * 查询报销申请关联的全部发票，按 ID 升序。
     */
    @Select("""
            SELECT *
            FROM biz_expense_invoice
            WHERE apply_id = #{applyId}
            ORDER BY id ASC
            """)
    List<ExpenseInvoice> selectByApplyId(@Param("applyId") Long applyId);

    /**
     * 统计用户尚未绑定报销申请的发票数量（限制待提交发票堆积）。
     */
    @Select("""
            SELECT COUNT(*)
            FROM biz_expense_invoice
            WHERE uploaded_by = #{uploaderId}
              AND apply_id IS NULL
            """)
    int countPendingByUploader(@Param("uploaderId") Long uploaderId);

    /**
     * 原子绑定发票到报销申请：仅绑定属于当前上传人且尚未绑定的发票。
     *
     * @return 实际绑定行数；与传入去重 ID 数量不一致说明并发冲突或发票已使用
     */
    @Update("""
            <script>
            UPDATE biz_expense_invoice
            SET apply_id = #{applyId}
            WHERE uploaded_by = #{uploaderId}
              AND apply_id IS NULL
              AND id IN
              <foreach collection="invoiceIds" item="invoiceId" open="(" separator="," close=")">
                #{invoiceId}
              </foreach>
            </script>
            """)
    int attachToApply(
            @Param("applyId") Long applyId,
            @Param("uploaderId") Long uploaderId,
            @Param("invoiceIds") List<Long> invoiceIds);

    /**
     * 原子删除仍未被报销申请绑定的本人发票元数据。
     *
     * @return 受影响行数；0 表示不存在、非本人或已绑定
     */
    @Delete("""
            DELETE FROM biz_expense_invoice
            WHERE id = #{invoiceId}
              AND uploaded_by = #{uploaderId}
              AND apply_id IS NULL
            """)
    int deleteUnbound(
            @Param("invoiceId") Long invoiceId,
            @Param("uploaderId") Long uploaderId);
}