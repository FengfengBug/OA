package com.oa.business.procurement.spi;

/**
 * 采购/用印业务所需的启用员工档案。
 *
 * @param id          用户 ID
 * @param displayName 展示姓名（real_name 优先，其次 nickname/username）
 * @param deptId      所属启用部门 ID
 * @param deptName    所属启用部门名称
 */
public record ProcurementEmployeeProfile(long id, String displayName, Long deptId, String deptName) {
}