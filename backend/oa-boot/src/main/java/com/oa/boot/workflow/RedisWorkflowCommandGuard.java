package com.oa.boot.workflow;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.spi.WorkflowCommandGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * 基于 Redis 的流程命令并发锁与幂等结果存储。
 *
 * <p>key 前缀统一为 {@code oa:wf:}：</p>
 * <ul>
 *   <li>互斥锁：{@code oa:wf:lock:<lockKey>}，值为随机 token，TTL 到期自动释放；
 *       释放时通过 Lua 脚本比较 token 后删除，避免误删其他请求持有的锁。</li>
 *   <li>幂等结果：{@code oa:wf:idem:<idempotencyKey>}，Redis Hash 保存首次执行响应字段，
 *       并设置 TTL。</li>
 * </ul>
 */
@Component
public class RedisWorkflowCommandGuard implements WorkflowCommandGuard {

    private static final Logger log = LoggerFactory.getLogger(RedisWorkflowCommandGuard.class);
    private static final String KEY_PREFIX = "oa:wf:";
    private static final String LOCK_PREFIX = KEY_PREFIX + "lock:";
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    private final Map<String, DesktopLock> desktopLocks = new ConcurrentHashMap<>();

    private final Map<String, DesktopReplay> desktopReplays = new ConcurrentHashMap<>();

    @Value("${oa.desktop.enabled:false}")
    private boolean desktopMode;

    public RedisWorkflowCommandGuard(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean tryLock(String lockKey, String token, Duration ttl) {
        if (desktopMode) {
            Instant now = Instant.now();
            boolean[] acquired = { false };
            desktopLocks.compute(LOCK_PREFIX + lockKey, (key, existing) -> {
                if (existing == null || existing.expiresAt().isBefore(now)) {
                    acquired[0] = true;
                    return new DesktopLock(token, now.plus(ttl));
                }
                return existing;
            });
            return acquired[0];
        }
        try {
            Boolean acquired = redis.opsForValue().setIfAbsent(LOCK_PREFIX + lockKey, token, ttl);
            return Boolean.TRUE.equals(acquired);
        } catch (DataAccessException ex) {
            log.warn("获取流程命令锁失败: lockKey={}, reason={}", lockKey, ex.getMessage());
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "流程操作锁服务暂不可用，请稍后重试", ex);
        }
    }

    @Override
    public void unlock(String lockKey, String token) {
        if (desktopMode) {
            desktopLocks.computeIfPresent(LOCK_PREFIX + lockKey,
                    (key, existing) -> existing.token().equals(token) ? null : existing);
            return;
        }
        try {
            redis.execute(UNLOCK_SCRIPT, List.of(LOCK_PREFIX + lockKey), token);
        } catch (DataAccessException ex) {
            log.warn("释放流程命令锁失败（将等待 TTL 自动过期）: lockKey={}, reason={}", lockKey, ex.getMessage());
        }
    }

    @Override
    public Optional<Map<String, String>> findReplay(String idempotencyKey) {
        if (desktopMode) {
            String key = KEY_PREFIX + idempotencyKey;
            DesktopReplay replay = desktopReplays.get(key);
            if (replay == null) {
                return Optional.empty();
            }
            if (replay.expiresAt().isBefore(Instant.now())) {
                desktopReplays.remove(key, replay);
                return Optional.empty();
            }
            return Optional.of(new LinkedHashMap<>(replay.fields()));
        }
        try {
            Map<Object, Object> entries = redis.opsForHash().entries(KEY_PREFIX + idempotencyKey);
            if (entries == null || entries.isEmpty()) {
                return Optional.empty();
            }
            Map<String, String> result = new LinkedHashMap<>();
            for (Map.Entry<Object, Object> entry : entries.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
                }
            }
            return result.isEmpty() ? Optional.empty() : Optional.of(result);
        } catch (DataAccessException ex) {
            log.warn("读取流程命令幂等结果失败: key={}, reason={}", idempotencyKey, ex.getMessage());
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "流程幂等存储暂不可用，请稍后重试", ex);
        }
    }

    @Override
    public void saveReplay(String idempotencyKey, Map<String, String> fields, Duration ttl) {
        if (fields == null || fields.isEmpty()) {
            return;
        }
        String key = KEY_PREFIX + idempotencyKey;
        if (desktopMode) {
            desktopReplays.put(key, new DesktopReplay(new LinkedHashMap<>(fields), Instant.now().plus(ttl)));
            return;
        }
        try {
            redis.opsForHash().putAll(key, fields);
            redis.expire(key, ttl);
        } catch (DataAccessException ex) {
            log.warn("保存流程命令幂等结果失败: key={}, reason={}", idempotencyKey, ex.getMessage());
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "流程幂等存储暂不可用，请稍后重试", ex);
        }
    }

    private record DesktopLock(String token, Instant expiresAt) {
    }

    private record DesktopReplay(Map<String, String> fields, Instant expiresAt) {
    }
}