package com.oa.boot.controller;

import java.sql.Connection;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.oa.common.api.Result;
import com.oa.system.entity.SysConfig;
import com.oa.system.mapper.SysConfigMapper;

/**
 * 基线验证接口：一次请求同时验证 Flyway 迁移、MyBatis-Plus 查询与统一返回结构。
 */
@Tag(name = "基线验证", description = "验证基础设施（数据库、Flyway、MyBatis-Plus）接入状态")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/baseline")
public class BaselineController {

    private final String applicationName;
    private final JdbcTemplate jdbcTemplate;
    private final SysConfigMapper sysConfigMapper;

    public BaselineController(@Value("${spring.application.name:oa}") String applicationName,
                              JdbcTemplate jdbcTemplate,
                              SysConfigMapper sysConfigMapper) {
        this.applicationName = applicationName;
        this.jdbcTemplate = jdbcTemplate;
        this.sysConfigMapper = sysConfigMapper;
    }

    @Operation(summary = "获取基线接入状态", description = "返回数据库版本、Flyway 最新迁移版本与 sys_config 查询结果")
    @GetMapping
    public Result<BaselineStatus> status() {
        String database = jdbcTemplate.execute((ConnectionCallback<String>) connection ->
                databaseProduct(connection));
        String migrationVersion = jdbcTemplate.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank DESC LIMIT 1",
                String.class);
        long configCount = sysConfigMapper.selectCount(null);
        SysConfig systemNameConfig = sysConfigMapper.selectOne(
                Wrappers.<SysConfig>lambdaQuery().eq(SysConfig::getConfigKey, "system.name"));
        String systemName = systemNameConfig == null ? null : systemNameConfig.getConfigValue();
        return Result.ok(new BaselineStatus(
                "UP",
                applicationName,
                database,
                migrationVersion,
                configCount,
                systemName));
    }

    private String databaseProduct(Connection connection) throws java.sql.SQLException {
        return connection.getMetaData().getDatabaseProductName()
                + " " + connection.getMetaData().getDatabaseProductVersion();
    }

    /**
     * 基线接入状态。
     *
     * @param status          服务状态
     * @param application     应用名称
     * @param database        数据库产品与版本
     * @param migrationVersion Flyway 最新已应用迁移版本
     * @param configCount     sys_config 记录数（MyBatis-Plus 查询）
     * @param systemName      系统名称配置值（MyBatis-Plus 查询）
     */
    @Schema(description = "基线接入状态")
    public record BaselineStatus(
            @Schema(description = "服务状态") String status,
            @Schema(description = "应用名称") String application,
            @Schema(description = "数据库产品与版本") String database,
            @Schema(description = "Flyway 最新已应用迁移版本") String migrationVersion,
            @Schema(description = "sys_config 记录数") long configCount,
            @Schema(description = "系统名称配置值") String systemName) {
    }
}