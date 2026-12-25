package com.oa.collaboration.file.dto;

import java.util.List;

import com.oa.common.datascope.DataScopeType;

/**
 * 文件中心数据范围（由控制层从 {@code DataScopeContext} 转换）。
 *
 * <p>可见规则：ALL 全部；SELF 仅上传人本人；DEPT / DEPT_AND_CHILD 仅 {@code deptIds} 内部门；NONE 无可见数据。</p>
 */
public record FileScope(DataScopeType scope, Long userId, List<Long> deptIds) {

    public FileScope {
        deptIds = deptIds == null ? List.of() : List.copyOf(deptIds);
    }

    public static FileScope none() {
        return new FileScope(DataScopeType.NONE, null, List.of());
    }

    public boolean hasVisibleData() {
        if (scope == null || scope == DataScopeType.NONE) {
            return false;
        }
        return switch (scope) {
            case ALL -> true;
            case SELF -> userId != null;
            case DEPT, DEPT_AND_CHILD -> !deptIds.isEmpty();
            case NONE -> false;
        };
    }
}