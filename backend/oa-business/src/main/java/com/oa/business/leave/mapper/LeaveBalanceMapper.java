package com.oa.business.leave.mapper;

import java.math.BigDecimal;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.business.leave.entity.LeaveBalance;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 年假余额 Mapper（原子更新，防止并发超额冻结或超额恢复）。
 */
public interface LeaveBalanceMapper extends BaseMapper<LeaveBalance> {

    /**
     * 查询用户指定年度的年假余额记录。
     */
    @Select("""
            SELECT *
            FROM leave_balance
            WHERE user_id = #{userId}
              AND balance_year = #{year}
            LIMIT 1
            """)
    LeaveBalance selectByUserAndYear(@Param("userId") Long userId, @Param("year") int year);

    /**
     * 当前读查询余额（锁定该行）：用于原子冻结失败后读取最新已提交余额，避免 REPEATABLE READ 旧快照导致提示的可用天数失真。
     */
    @Select("""
            SELECT *
            FROM leave_balance
            WHERE user_id = #{userId}
              AND balance_year = #{year}
            LIMIT 1
            FOR UPDATE
            """)
    LeaveBalance selectByUserAndYearForUpdate(@Param("userId") Long userId, @Param("year") int year);

    /**
     * 惰性初始化用户年度余额：不存在时按默认额度插入；已存在时不修改额度与使用情况。
     */
    @Insert("""
            INSERT INTO leave_balance
                (user_id, balance_year, total_days, used_days, frozen_days, created_by, updated_by, created_at, updated_at)
            VALUES
                (#{userId}, #{year}, #{totalDays}, 0.0, 0.0, #{operatorId}, #{operatorId}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE updated_at = updated_at
            """)
    int ensureBalance(
            @Param("userId") Long userId,
            @Param("year") int year,
            @Param("totalDays") BigDecimal totalDays,
            @Param("operatorId") Long operatorId);

    /**
     * 申请年假时冻结天数：仅当可用天数（total - used - frozen）足够时原子增加 frozen_days。
     *
     * @return 受影响行数；0 表示余额不足或记录不存在
     */
    @Update("""
            UPDATE leave_balance
            SET frozen_days = frozen_days + #{days},
                updated_by = #{operatorId},
                updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
              AND balance_year = #{year}
              AND total_days - used_days - frozen_days >= #{days}
            """)
    int freezeDays(
            @Param("userId") Long userId,
            @Param("year") int year,
            @Param("days") BigDecimal days,
            @Param("operatorId") Long operatorId);

    /**
     * 销假时恢复已使用天数：仅当 used_days 足够时原子减少 used_days。
     *
     * @return 受影响行数；0 表示余额状态异常或记录不存在
     */
    @Update("""
            UPDATE leave_balance
            SET used_days = used_days - #{days},
                updated_by = #{operatorId},
                updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
              AND balance_year = #{year}
              AND used_days >= #{days}
            """)
    int restoreUsedDays(
            @Param("userId") Long userId,
            @Param("year") int year,
            @Param("days") BigDecimal days,
            @Param("operatorId") Long operatorId);

    /**
     * 审批通过结算年假：冻结天数转已使用天数（frozen_days -= days, used_days += days）。
     * 仅当冻结天数足够时原子更新。
     *
     * @return 受影响行数；0 表示余额状态异常或记录不存在
     */
    @Update("""
            UPDATE leave_balance
            SET used_days = used_days + #{days},
                frozen_days = frozen_days - #{days},
                updated_by = #{operatorId},
                updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
              AND balance_year = #{year}
              AND frozen_days >= #{days}
            """)
    int settleFrozenDays(
            @Param("userId") Long userId,
            @Param("year") int year,
            @Param("days") BigDecimal days,
            @Param("operatorId") Long operatorId);

    /**
     * 审批驳回/撤回释放年假冻结：frozen_days -= days。仅当冻结天数足够时原子更新。
     *
     * @return 受影响行数；0 表示余额状态异常或记录不存在
     */
    @Update("""
            UPDATE leave_balance
            SET frozen_days = frozen_days - #{days},
                updated_by = #{operatorId},
                updated_at = CURRENT_TIMESTAMP
            WHERE user_id = #{userId}
              AND balance_year = #{year}
              AND frozen_days >= #{days}
            """)
    int releaseFrozenDays(
            @Param("userId") Long userId,
            @Param("year") int year,
            @Param("days") BigDecimal days,
            @Param("operatorId") Long operatorId);
}