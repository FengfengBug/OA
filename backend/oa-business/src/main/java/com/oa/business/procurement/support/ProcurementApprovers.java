package com.oa.business.procurement.support;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.oa.business.procurement.spi.ProcurementEmployeeDirectory;

/**
 * 采购/用印流程审批人解析规则（多级审批 + 多实例财务会签）。
 *
 * <ul>
 *   <li>部门负责人：{@code sys_dept.leader_user_id}，启用且不能是申请人；</li>
 *   <li>财务会签：启用角色（默认 {@code FINANCE}）下全部启用用户按用户 ID 升序，剔除申请人后去重，
 *       至少 {@code minUsers} 人，最多取前 {@code maxUsers} 人；</li>
 *   <li>总经理审批：启用角色（默认 {@code GM}）下用户 ID 最小的启用用户，不能是申请人。</li>
 * </ul>
 */
public final class ProcurementApprovers {

    private ProcurementApprovers() {
    }

    public static long resolveDepartmentLeader(
            ProcurementEmployeeDirectory directory, long deptId, long applicantId, String flowName) {
        long leader = directory.findActiveDepartmentLeader(deptId)
                .orElseThrow(() -> ProcurementSupport.badRequest(
                        "所属部门未配置有效负责人，无法发起" + flowName));
        if (leader == applicantId) {
            throw ProcurementSupport.badRequest(
                    "申请人不能同时作为部门审批人，请联系管理员配置部门负责人");
        }
        return leader;
    }

    public static List<Long> resolveFinanceCountersign(
            ProcurementEmployeeDirectory directory,
            long applicantId,
            String financeRoleCode,
            int minUsers,
            int maxUsers) {
        List<Long> activeUsers = directory.findActiveUserIdsByRoleCode(financeRoleCode);
        List<Long> eligible = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        if (activeUsers != null) {
            for (Long userId : activeUsers) {
                if (userId == null || userId <= 0 || userId == applicantId) {
                    continue;
                }
                if (seen.add(userId)) {
                    eligible.add(userId);
                }
            }
        }
        if (eligible.size() < minUsers) {
            throw ProcurementSupport.badRequest(
                    "未找到足够的财务会签审批人（角色 " + financeRoleCode + "，至少需要 " + minUsers
                            + " 名有效用户且不含申请人）");
        }
        if (eligible.size() > maxUsers) {
            return List.copyOf(eligible.subList(0, maxUsers));
        }
        return List.copyOf(eligible);
    }

    public static long resolveGeneralManager(
            ProcurementEmployeeDirectory directory, long applicantId, String gmRoleCode, String scenarioLabel) {
        long gm = directory.findFirstActiveUserByRoleCode(gmRoleCode)
                .orElseThrow(() -> ProcurementSupport.badRequest(
                        "未找到有效的总经理审批人（角色 " + gmRoleCode + "），大额" + scenarioLabel + "无法发起流程"));
        if (gm == applicantId) {
            throw ProcurementSupport.badRequest("申请人不能同时作为总经理审批人");
        }
        return gm;
    }
}