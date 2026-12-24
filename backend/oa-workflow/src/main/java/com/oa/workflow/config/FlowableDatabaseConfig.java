package com.oa.workflow.config;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.flowable.common.engine.impl.AbstractEngineConfiguration;
import org.flowable.eventregistry.spring.SpringEventRegistryEngineConfiguration;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.flowable.spring.boot.EngineConfigurationConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Flowable 数据库 catalog 配置。
 *
 * <p>Flowable 在启动与建表前通过 JDBC {@code DatabaseMetaData.getTables(catalog, schema, "ACT_GE_PROPERTY", ...)}
 * 判断元数据表是否存在。MySQL Connector/J 在 catalog 为空时会跨库查找同名表：若同一 MySQL 实例的另一个库已存在
 * Flowable 表，新库会误判为“表已存在”并尝试执行升级脚本，导致首次启动失败。这里在未显式配置
 * {@code flowable.database-catalog} 时，从当前连接读取实际 catalog（即 JDBC URL 中的数据库名）并绑定到
 * 流程引擎与事件注册引擎；由流程引擎托管的 IDM 子引擎会通过 {@code IdmEngineConfigurator} 继承
 * {@code databaseCatalog}，因此元数据检查严格限定在当前库内。</p>
 */
@Configuration
public class FlowableDatabaseConfig {

    @Bean
    public EngineConfigurationConfigurer<SpringProcessEngineConfiguration> processDatabaseCatalogConfigurer(
            DataSource dataSource) {
        return configuration -> applyCurrentCatalog(dataSource, configuration);
    }

    @Bean
    public EngineConfigurationConfigurer<SpringEventRegistryEngineConfiguration> eventRegistryDatabaseCatalogConfigurer(
            DataSource dataSource) {
        return configuration -> applyCurrentCatalog(dataSource, configuration);
    }

    static void applyCurrentCatalog(DataSource dataSource, AbstractEngineConfiguration configuration) {
        String configuredCatalog = configuration.getDatabaseCatalog();
        if (configuredCatalog != null && !configuredCatalog.isBlank()) {
            return;
        }
        try (Connection connection = dataSource.getConnection()) {
            String catalog = connection.getCatalog();
            if (catalog != null && !catalog.isBlank()) {
                configuration.setDatabaseCatalog(catalog);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("无法读取当前数据库 catalog，Flowable 无法安全校验元数据表", e);
        }
    }
}