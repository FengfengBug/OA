package com.oa.business.leave.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 请假业务配置启用。
 */
@Configuration
@EnableConfigurationProperties(LeaveProperties.class)
public class LeaveConfiguration {
}