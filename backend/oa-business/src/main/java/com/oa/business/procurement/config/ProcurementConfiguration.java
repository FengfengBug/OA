package com.oa.business.procurement.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 采购/用印业务配置启用。
 */
@Configuration
@EnableConfigurationProperties({PurchaseProperties.class, SealProperties.class})
public class ProcurementConfiguration {
}