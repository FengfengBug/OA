package com.oa.common.datascope;

import java.util.List;

/**
 * 一次数据权限解析结果：当前生效范围、用户、所属部门及可见部门集合。
 *
 * @param scope    最终生效的数据范围（多角色合并后的结果）
 * @param userId   当前用户 ID，可能为 {@code null}
 * @param deptId   当前用户所属部门 ID，可能为 {@code null}
 * @param deptIds  可见部门 ID 列表：{@code DEPT}/{@code DEPT_AND_CHILD} 时非空，其余为空列表
 */
public record DataScopeContext(DataScopeType scope, Long userId, Long deptId, List<Long> deptIds) {

    public DataScopeContext {
        scope = scope == null ? DataScopeType.NONE : scope;
        deptIds = deptIds == null ? List.of() : List.copyOf(deptIds);
    }

    /**
     * 无可见数据（未认证、用户停用/删除或所属部门不可用）。
     */
    public static DataScopeContext none(Long userId) {
        return new DataScopeContext(DataScopeType.NONE, userId, null, List.of());
    }

    /**
     * 全公司范围。
     */
    public static DataScopeContext all(Long userId, Long deptId) {
        return new DataScopeContext(DataScopeType.ALL, userId, deptId, List.of());
    }

    /**
     * 本人范围。
     */
    public static DataScopeContext self(Long userId, Long deptId) {
        return new DataScopeContext(DataScopeType.SELF, userId, deptId, List.of());
    }

    /**
     * 部门范围（本部门或本部门及下级）。
     */
    public static DataScopeContext dept(DataScopeType scope, Long userId, Long deptId, List<Long> deptIds) {
        return new DataScopeContext(scope, userId, deptId, deptIds);
    }

    public boolean isAll() {
        return scope == DataScopeType.ALL;
    }

    /**
     * 是否存在可见数据；{@code NONE} 时返回 {@code false}。
     */
    public boolean hasData() {
        return scope != DataScopeType.NONE;
    }
}