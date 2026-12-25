package com.oa.boot.it;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Task9.3 集成测试并发辅助：所有任务在各自线程中就绪后同一时刻放行，保证真实并发竞争而非顺序执行。
 */
final class ItConcurrencySupport {

    private static final int START_TIMEOUT_SECONDS = 15;
    private static final int TASK_TIMEOUT_SECONDS = 30;

    private ItConcurrencySupport() {
    }

    static <T> List<T> runAll(List<? extends Callable<T>> tasks) throws Exception {
        int count = tasks.size();
        if (count == 0) {
            return List.of();
        }
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>(count);
        try (ExecutorService executor = Executors.newFixedThreadPool(count)) {
            for (Callable<T> task : tasks) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("并发测试等待启动信号超时");
                    }
                    return task.call();
                }));
            }
            if (!ready.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("并发测试线程未在限定时间内就绪");
            }
            start.countDown();
            List<T> results = new ArrayList<>(count);
            for (Future<T> future : futures) {
                try {
                    results.add(future.get(TASK_TIMEOUT_SECONDS, TimeUnit.SECONDS));
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    if (cause instanceof Exception exception) {
                        throw exception;
                    }
                    if (cause instanceof Error error) {
                        throw error;
                    }
                    throw new IllegalStateException("并发测试任务执行失败", cause);
                } catch (TimeoutException ex) {
                    throw new IllegalStateException("并发测试任务执行超时（" + TASK_TIMEOUT_SECONDS + "s）", ex);
                }
            }
            return results;
        }
    }
}