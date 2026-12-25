package com.oa.collaboration.notice.mapper;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.collaboration.notice.entity.AnnouncementRead;

import org.apache.ibatis.annotations.Param;

/**
 * 公告已读回执 Mapper（SQL 位于 {@code mapper/notice/AnnouncementReadMapper.xml}）。
 */
public interface AnnouncementReadMapper extends BaseMapper<AnnouncementRead> {

    AnnouncementRead selectByNoticeAndUser(
            @Param("noticeId") Long noticeId,
            @Param("userId") Long userId);

    List<AnnouncementRead> selectByUserAndNoticeIds(
            @Param("userId") Long userId,
            @Param("noticeIds") List<Long> noticeIds);

    /**
     * 幂等写入单条已读回执：已存在时忽略，返回本次新插入行数。
     */
    int insertIgnore(
            @Param("noticeId") Long noticeId,
            @Param("userId") Long userId,
            @Param("now") LocalDateTime now);

    /**
     * 为当前用户补齐全部已发布公告的已读回执，返回本次新插入行数。
     */
    int insertMissingForPublished(
            @Param("userId") Long userId,
            @Param("now") LocalDateTime now);
}