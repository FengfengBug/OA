package com.oa.business.expense.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 报销业务配置启用。
 */
@Configuration
@EnableConfigurationProperties(ExpenseProperties.class)
public class ExpenseConfiguration {
}