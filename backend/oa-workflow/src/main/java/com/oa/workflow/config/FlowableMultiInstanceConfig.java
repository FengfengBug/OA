package com.oa.workflow.config;

import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Flowable 并行多实例执行策略配置。
 *
 * <p>Flowable 8 默认开启 {@code parallelMultiInstanceAsyncLeave=true}：并行会签每完成一个非最后实例，
 * 不在当前审批事务内同步更新多实例根执行，而是投递 {@code parallel-multi-instance-complete} 异步作业，
 * 由异步执行器稍后推进计数。OA 的审批链路是同步 HTTP 请求/响应模型，下一位会签人往往在上一请求返回后
 * 立刻提交；若异步作业与下一次 {@code taskService.complete} 并发读写同一条执行记录，就会触发
 * {@code FlowableOptimisticLockingException}（表现为 409「流程状态已被其他操作变更」），且接口响应中的
 * 活跃任务/流程结束状态也可能滞后。</p>
 *
 * <p>关闭该优化后，每个会签实例的完成在当前审批事务内同步落库：最后一位会签人同意时，同一事务内完成
 * 多实例收敛并流转到金额网关/总经理审批或流程结束，响应状态与数据库一致，也避免后台作业与审批请求的
 * 自竞争。对于 OA 以同步交互为主的会签场景，这是更确定、更安全的执行语义。</p>
 */
@Configuration
public class FlowableMultiInstanceConfig {

    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> parallelMultiInstanceSyncLeaveConfigurer() {
        return configuration -> configuration.setParallelMultiInstanceAsyncLeave(false);
    }

    static void applySyncLeave(SpringProcessEngineConfiguration configuration) {
        configuration.setParallelMultiInstanceAsyncLeave(false);
    }
}