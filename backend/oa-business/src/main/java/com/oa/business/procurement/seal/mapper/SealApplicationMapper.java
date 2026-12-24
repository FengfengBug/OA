package com.oa.business.procurement.seal.mapper;

import java.time.LocalDateTime;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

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

    /**
     * 审批回调终态更新：仅当用印申请仍为 RUNNING 且匹配流程实例时更新状态；审批通过（APPROVED）
     * 同时写入归档时间 archived_at（归档编号在提交时已预留），驳回/撤回保持 archived_at 为空。
     * 返回 0 表示记录不存在或已处理（幂等忽略）。
     */
    @Update("""
            UPDATE biz_seal_apply
            SET status = #{status},
                archived_at = CASE WHEN #{status} = 'APPROVED' THEN #{now} ELSE archived_at END,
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