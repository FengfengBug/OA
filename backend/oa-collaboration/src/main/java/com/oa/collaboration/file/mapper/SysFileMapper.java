package com.oa.collaboration.file.mapper;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.file.dto.FileUserProfile;
import com.oa.collaboration.file.entity.SysFile;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 文件中心 Mapper（XML 实现，Task7.4）。
 */
@Mapper
public interface SysFileMapper extends BaseMapper<SysFile> {

    Page<SysFile> selectFilePage(
            Page<SysFile> page,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds,
            @Param("keyword") String keyword,
            @Param("category") String category);

    SysFile selectVisibleById(
            @Param("id") Long id,
            @Param("scopeType") String scopeType,
            @Param("scopeUserId") Long scopeUserId,
            @Param("deptIds") List<Long> deptIds);

    FileUserProfile selectActiveUserProfile(@Param("userId") Long userId);

    int softDelete(@Param("id") Long id, @Param("updatedAt") LocalDateTime updatedAt);
}