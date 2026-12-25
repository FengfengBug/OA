package com.oa.collaboration.notice.mapper;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.notice.entity.Announcement;

import org.apache.ibatis.annotations.Param;

/**
 * 公告通知主表 Mapper（SQL 位于 {@code mapper/notice/AnnouncementMapper.xml}）。
 */
public interface AnnouncementMapper extends BaseMapper<Announcement> {

    /**
     * 面向阅读者的已发布公告分页：置顶优先、发布时间倒序；支持分类/优先级/标题摘要正文关键字与个人已读筛选。
     */
    IPage<Announcement> selectPublishedPage(
            Page<Announcement> page,
            @Param("userId") Long userId,
            @Param("category") String category,
            @Param("priority") String priority,
            @Param("readStatus") String readStatus,
            @Param("keyword") String keyword);

    /**
     * 管理视图分页：全部状态（可选状态/分类/优先级/关键字筛选），按 ID 倒序。
     */
    IPage<Announcement> selectManagePage(
            Page<Announcement> page,
            @Param("status") String status,
            @Param("category") String category,
            @Param("priority") String priority,
            @Param("keyword") String keyword);

    /**
     * 查询未删除公告（任意状态）。
     */
    Announcement selectActiveById(@Param("id") Long id);

    /**
     * 仅在草稿状态更新公告内容，返回 0 表示不存在或状态已变更。
     */
    int updateDraft(Announcement announcement);

    /**
     * 草稿 → 已发布（仅 DRAFT 可发布），写入发布时间与更新人。
     */
    int publishDraft(
            @Param("id") Long id,
            @Param("operatorId") Long operatorId,
            @Param("now") LocalDateTime now);

    /**
     * 已发布 → 已下架（仅 PUBLISHED 可下架），记录下架人/时间/原因。
     */
    int withdrawPublished(
            @Param("id") Long id,
            @Param("operatorId") Long operatorId,
            @Param("reason") String reason,
            @Param("now") LocalDateTime now);

    /**
     * 仅在草稿状态逻辑删除公告。
     */
    int softDeleteDraft(
            @Param("id") Long id,
            @Param("operatorId") Long operatorId,
            @Param("now") LocalDateTime now);

    /**
     * 批量统计指定公告的已读人数（仅计入启用且未删除用户）。
     */
    List<AnnouncementReadCount> selectReadCounts(@Param("noticeIds") List<Long> noticeIds);
}