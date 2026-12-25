package com.oa.business.attendance.dto;

import java.util.List;

import com.oa.common.datascope.DataScopeType;

/**
 * 考勤查询的数据范围快照，由接口层根据当前用户 RBAC 数据范围解析后传入。
 *
 * @param scope   数据范围
 * @param userId  当前用户 ID
 * @param deptIds 可见部门 ID（DEPT/DEPT_AND_CHILD 时非空）
 */
public record AttendanceScope(DataScopeType scope, Long userId, List<Long> deptIds) {

    public AttendanceScope {
        scope = scope == null ? DataScopeType.NONE : scope;
        userId = userId == null ? null : userId;
        deptIds = deptIds == null ? List.of() : List.copyOf(deptIds);
    }

    public static AttendanceScope none() {
        return new AttendanceScope(DataScopeType.NONE, null, List.of());
    }

    public static AttendanceScope self(Long userId) {
        return new AttendanceScope(DataScopeType.SELF, userId, List.of());
    }

    /** 当前数据范围是否存在可见数据（部门范围需至少一个可见部门）。 */
    public boolean hasVisibleData() {
        return switch (scope) {
            case ALL -> true;
            case SELF -> userId != null && userId > 0;
            case DEPT, DEPT_AND_CHILD -> !deptIds.isEmpty();
            case NONE -> false;
        };
    }
}