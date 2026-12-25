package com.oa.business.attendance.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 考勤业务配置启用与可替换时钟。
 */
@Configuration
@EnableConfigurationProperties(AttendanceProperties.class)
public class AttendanceConfiguration {

    public static final String CLOCK_BEAN = "attendanceClock";

    @Bean(CLOCK_BEAN)
    public Clock attendanceClock() {
        return Clock.systemDefaultZone();
    }
}