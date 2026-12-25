package com.oa.business.dashboard.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 数据看板指标配置：提供可替换时钟，用于月度考勤默认月份计算。
 */
@Configuration
public class DashboardConfiguration {

    public static final String CLOCK_BEAN = "dashboardClock";

    @Bean(CLOCK_BEAN)
    public Clock dashboardClock() {
        return Clock.systemDefaultZone();
    }
}