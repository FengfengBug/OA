package com.oa.collaboration.file.config;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 文件中心配置启用与可替换时钟。
 */
@Configuration
@EnableConfigurationProperties(FileProperties.class)
public class FileConfiguration {

    public static final String CLOCK_BEAN = "fileCenterClock";

    @Bean(CLOCK_BEAN)
    public Clock fileCenterClock() {
        return Clock.systemDefaultZone();
    }
}