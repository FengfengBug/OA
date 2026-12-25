package com.oa.collaboration.notice.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import org.apache.ibatis.annotations.Param;

/**
 * 公告接收人（启用用户）查询 Mapper（SQL 位于 {@code mapper/notice/AnnouncementRecipientMapper.xml}）。
 */
public interface AnnouncementRecipientMapper {

    /**
     * 当前启用且未删除的用户 ID 列表（公告实时通知接收范围）。
     */
    List<Long> selectActiveUserIds();

    /**
     * 当前启用且未删除的用户数量（公告统计接收人总数）。
     */
    int countActiveUsers();

    /**
     * 查询启用用户简要资料（发布人快照与权限校验）。
     */
    AnnouncementUserRow selectActiveUserById(@Param("userId") Long userId);

    /**
     * 分页查询公告接收人及已读状态；readStatus 支持 ALL/READ/UNREAD，keyword 匹配用户名/姓名/部门名。
     */
    IPage<AnnouncementRecipientRow> selectRecipientPage(
            Page<AnnouncementRecipientRow> page,
            @Param("noticeId") Long noticeId,
            @Param("readStatus") String readStatus,
            @Param("keyword") String keyword);

    /**
     * 查询当前用户在已发布公告维度的总数、已读数与未读紧急公告数。
     */
    AnnouncementOverviewRow selectUserOverview(@Param("userId") Long userId);
}