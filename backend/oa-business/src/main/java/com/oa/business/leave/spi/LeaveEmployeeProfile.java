package com.oa.business.leave.spi;

/**
 * 员工组织档案快照（用于请假申请落库时保存申请人姓名与部门快照）。
 *
 * @param id          用户 ID
 * @param displayName 展示姓名（real_name 优先，回退 nickname/username）
 * @param deptId      所属启用部门 ID
 * @param deptName    所属启用部门名称
 */
public record LeaveEmployeeProfile(long id, String displayName, long deptId, String deptName) {
}