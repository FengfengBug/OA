package com.oa.workflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.flowable.spring.SpringProcessEngineConfiguration;
import org.junit.jupiter.api.Test;

class FlowableMultiInstanceConfigTest {

    @Test
    void disablesParallelMultiInstanceAsyncLeaveSoCountersignCompletesInApprovalTransaction() {
        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();
        assertThat(configuration.isParallelMultiInstanceAsyncLeave()).isTrue();

        FlowableMultiInstanceConfig.applySyncLeave(configuration);

        assertThat(configuration.isParallelMultiInstanceAsyncLeave()).isFalse();
    }

    @Test
    void configurerBeanAppliesSyncLeave() {
        SpringProcessEngineConfiguration configuration = new SpringProcessEngineConfiguration();
        FlowableMultiInstanceConfig config = new FlowableMultiInstanceConfig();

        config.parallelMultiInstanceSyncLeaveConfigurer().configure(configuration);

        assertThat(configuration.isParallelMultiInstanceAsyncLeave()).isFalse();
    }
}