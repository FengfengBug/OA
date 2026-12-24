package com.oa.business.expense.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.business.expense.entity.ExpenseItem;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 报销明细 Mapper。
 */
public interface ExpenseItemMapper extends BaseMapper<ExpenseItem> {

    /**
     * 按申请与明细顺序查询全部费用明细。
     */
    @Select("""
            SELECT *
            FROM biz_expense_item
            WHERE apply_id = #{applyId}
            ORDER BY sort_order ASC, id ASC
            """)
    List<ExpenseItem> selectByApplyId(@Param("applyId") Long applyId);
}