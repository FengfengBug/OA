package com.oa.business.procurement.purchase.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.purchase.entity.PurchaseApplication;
import com.oa.common.datascope.DataPermission;

/**
 * 采购申请主表 Mapper。分页/详情查询通过 {@link DataPermission} 在 SQL 层按数据权限范围过滤，
 * 归属列为 {@code biz_purchase_apply.created_by} / {@code dept_id}。
 */
@Mapper
public interface PurchaseApplicationMapper extends BaseMapper<PurchaseApplication> {

    @DataPermission(table = "biz_purchase_apply")
    IPage<PurchaseApplication> selectScopedPage(
            Page<PurchaseApplication> page,
            @Param("status") String status,
            @Param("keyword") String keyword);

    @DataPermission(table = "biz_purchase_apply")
    PurchaseApplication selectScopedById(@Param("id") Long id);

    PurchaseApplication selectByRequesterAndRequestId(
            @Param("requesterId") Long requesterId,
            @Param("requestId") String requestId);
}