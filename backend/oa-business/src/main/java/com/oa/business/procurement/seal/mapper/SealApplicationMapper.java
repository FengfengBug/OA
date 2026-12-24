package com.oa.business.procurement.seal.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.seal.entity.SealApplication;
import com.oa.common.datascope.DataPermission;

/**
 * 用印申请 Mapper。分页/详情查询通过 {@link DataPermission} 在 SQL 层按数据权限范围过滤，
 * 归属列为 {@code biz_seal_apply.created_by} / {@code dept_id}。
 */
@Mapper
public interface SealApplicationMapper extends BaseMapper<SealApplication> {

    @DataPermission(table = "biz_seal_apply")
    IPage<SealApplication> selectScopedPage(
            Page<SealApplication> page,
            @Param("status") String status,
            @Param("sealType") String sealType,
            @Param("keyword") String keyword);

    @DataPermission(table = "biz_seal_apply")
    SealApplication selectScopedById(@Param("id") Long id);

    SealApplication selectByRequesterAndRequestId(
            @Param("requesterId") Long requesterId,
            @Param("requestId") String requestId);
}