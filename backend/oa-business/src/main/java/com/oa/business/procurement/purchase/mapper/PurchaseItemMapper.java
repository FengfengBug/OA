package com.oa.business.procurement.purchase.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.business.procurement.purchase.entity.PurchaseItem;

/**
 * 采购明细 Mapper。
 */
@Mapper
public interface PurchaseItemMapper extends BaseMapper<PurchaseItem> {

    @Select("""
            SELECT *
            FROM biz_purchase_item
            WHERE apply_id = #{applyId}
            ORDER BY sort_order ASC, id ASC
            """)
    List<PurchaseItem> selectByApplyId(@Param("applyId") Long applyId);
}