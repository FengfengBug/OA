package com.oa.workflow.spi;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * 流程命令并发锁与幂等结果存储扩展点。
 *
 * <p>由 {@code oa-boot} 基于 Redis 实现（key 前缀 {@code oa:wf:}）。{@code WorkflowService} 在所有
 * 写命令入口先获取短时互斥锁，防止同一任务/实例/业务单据并发重复提交；成功后保存幂等结果，
 * 同一操作人重复请求（相同 {@code Idempotency-Key} 或自然幂等键在 TTL 内）直接重放首次结果。</p>
 */
public interface WorkflowCommandGuard {

    /**
     * 尝试获取互斥锁。
     *
     * @param lockKey 锁键（不含实现前缀）
     * @param token   本次持有令牌，释放时用于校验归属
     * @param ttl     锁有效期
     * @return 获取成功返回 {@code true}；已被占用返回 {@code false}
     */
    boolean tryLock(String lockKey, String token, Duration ttl);

    /**
     * 释放互斥锁（仅当当前值等于 token 时删除）。
     *
     * @param lockKey 锁键
     * @param token   锁持有令牌
     */
    void unlock(String lockKey, String token);

    /**
     * 查询已保存的幂等结果。
     *
     * @param idempotencyKey 幂等键（不含实现前缀）
     * @return 首次执行保存的字段；不存在或已过期返回空
     */
    Optional<Map<String, String>> findReplay(String idempotencyKey);

    /**
     * 保存幂等结果。
     *
     * @param idempotencyKey 幂等键
     * @param fields         结果字段
     * @param ttl            有效期
     */
    void saveReplay(String idempotencyKey, Map<String, String> fields, Duration ttl);
}