package com.oa.workflow.spi;

/**
 * 流程参与人校验与画像扩展点。
 *
 * <p>Flowable 的 IDM 表不用于 OA 登录与人员管理；流程办理人统一使用 {@code sys_user.id} 字符串。
 * 本接口由 {@code oa-boot} 基于 {@code sys_user}/{@code sys_role} 实现，提供服务层所需的最小用户信息。</p>
 */
public interface WorkflowUserDirectory {

    /**
     * 查询未删除且启用的用户画像。
     *
     * @param userId OA 用户 ID
     * @return 用户画像；用户不存在、已删除或已停用时返回空
     */
    java.util.Optional<WorkflowUserProfile> findActiveUser(long userId);
}