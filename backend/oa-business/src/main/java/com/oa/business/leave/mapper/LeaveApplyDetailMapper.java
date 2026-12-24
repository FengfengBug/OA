package com.oa.business.leave.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.business.leave.entity.LeaveApplyDetail;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 请假申请明细 Mapper。
 */
public interface LeaveApplyDetailMapper extends BaseMapper<LeaveApplyDetail> {

    /**
     * 按申请 ID 查询明细，按日期与时段顺序（AM → FULL → PM）返回。
     */
    @Select("""
            SELECT *
            FROM biz_leave_apply_detail
            WHERE apply_id = #{applyId}
            ORDER BY leave_date ASC,
                     CASE period WHEN 'AM' THEN 1 WHEN 'FULL' THEN 2 ELSE 3 END ASC,
                     id ASC
            """)
    List<LeaveApplyDetail> selectByApplyId(@Param("applyId") Long applyId);
}