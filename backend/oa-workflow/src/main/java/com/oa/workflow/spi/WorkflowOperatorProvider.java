package com.oa.workflow.spi;

/**
 * 当前流程操作人提供者。
 *
 * <p>{@code oa-workflow} 不依赖 Spring Security；由 {@code oa-boot} 从当前认证上下文解析
 * OA 用户 ID（{@code sys_user.id}）并实现本接口，供 {@code WorkflowService} 校验任务归属与记录操作人。</p>
 */
public interface WorkflowOperatorProvider {

    /**
     * 返回当前已认证用户的 OA 用户 ID。
     *
     * @return 用户 ID（正整数）
     */
    Long currentUserId();
}