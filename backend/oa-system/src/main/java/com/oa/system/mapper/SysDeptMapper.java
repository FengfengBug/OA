package com.oa.system.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.system.entity.SysDept;

/**
 * 部门 Mapper。
 */
public interface SysDeptMapper extends BaseMapper<SysDept> {

    /**
     * 查询某部门及其全部启用且未删除的下级部门 ID（包含自身）。
     *
     * <p>使用物化路径 {@code sys_dept.ancestors} 做前缀匹配：给定部门的完整子树路径为
     * {@code ancestors + "," + deptId}，直接下级满足 {@code ancestors = path}，
     * 更深层下级满足 {@code ancestors LIKE CONCAT(path, ',%')}。</p>
     *
     * @param deptId 部门 ID
     * @param path   由服务层根据已校验的 {@code ancestors} 拼接的完整子树路径（如 {@code 0,1,3}）
     * @return 启用且未删除的部门 ID 列表（升序）
     */
    @Select("""
            SELECT id
            FROM sys_dept
            WHERE deleted = 0
              AND status = 1
              AND (id = #{deptId}
                   OR ancestors = #{path}
                   OR ancestors LIKE CONCAT(#{path}, ',%'))
            ORDER BY id ASC
            """)
    List<Long> selectActiveSubtreeIds(@Param("deptId") Long deptId, @Param("path") String path);
}