package com.oa.business.expense.spi;

/**
 * 员工组织档案快照（用于报销申请落库时保存申请人姓名与部门快照）。
 *
 * @param id          用户 ID
 * @param displayName 展示姓名（real_name 优先，回退 nickname/username）
 * @param deptId      所属启用部门 ID
 * @param deptName    所属启用部门名称
 */
public record ExpenseEmployeeProfile(long id, String displayName, long deptId, String deptName) {
}