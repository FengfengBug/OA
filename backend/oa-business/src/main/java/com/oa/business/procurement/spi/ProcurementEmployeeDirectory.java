package com.oa.business.procurement.spi;

import java.util.List;
import java.util.Optional;

/**
 * 采购/用印业务所需的组织与人员目录端口。
 *
 * <p>由启动模块基于 {@code sys_user}/{@code sys_dept}/{@code sys_role} 提供实现，
 * 业务模块不直接依赖 {@code oa-system}，便于单元测试替换与后续组织模型演进。</p>
 */
public interface ProcurementEmployeeDirectory {

    /**
     * 查询启用且未删除的用户及其启用部门。
     *
     * @param userId 用户 ID
     * @return 员工档案；用户或部门不可用时为空
     */
    Optional<ProcurementEmployeeProfile> findActiveEmployee(long userId);

    /**
     * 查询启用部门的启用负责人用户 ID（{@code sys_dept.leader_user_id}）。
     *
     * @param deptId 部门 ID
     * @return 有效负责人用户 ID；部门无负责人或负责人不可用时为空
     */
    Optional<Long> findActiveDepartmentLeader(long deptId);

    /**
     * 按启用角色编码查询全部启用用户 ID（按用户 ID 升序），用于多实例财务会签审批人集合解析。
     *
     * @param roleCode 角色编码（如 FINANCE）
     * @return 启用用户 ID 列表（可能为空）
     */
    List<Long> findActiveUserIdsByRoleCode(String roleCode);

    /**
     * 按启用角色编码查找首个启用用户 ID（按用户 ID 升序），用于总经理等单人审批人解析。
     *
     * @param roleCode 角色编码（如 GM）
     * @return 用户 ID；不存在时为空
     */
    Optional<Long> findFirstActiveUserByRoleCode(String roleCode);
}