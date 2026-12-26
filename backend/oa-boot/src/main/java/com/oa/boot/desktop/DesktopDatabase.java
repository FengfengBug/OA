package com.oa.boot.desktop;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.function.Consumer;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * 桌面启动器数据库准备：检查 MySQL 连通性、按需创建数据库，并在空库首次启动时导入内置演示数据。
 */
final class DesktopDatabase {

    private DesktopDatabase() {
    }

    static String testConnection(DesktopConfig config) throws Exception {
        ensureDatabase(config);
        try (Connection connection = open(config, true);
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT VERSION()")) {
            rs.next();
            return rs.getString(1);
        }
    }

    static void ensureDatabase(DesktopConfig config) throws Exception {
        try {
            Class.forName("com.mysql.cj.jdbc.Driver");
        } catch (ClassNotFoundException ex) {
            throw new IllegalStateException("内置 MySQL 驱动缺失，无法连接数据库", ex);
        }
        try (Connection connection = open(config, true);
                Statement statement = connection.createStatement();
                ResultSet rs = statement.executeQuery("SELECT 1")) {
            rs.next();
            return;
        } catch (SQLException dbError) {
            // 目标数据库可能尚未创建：连接 MySQL 实例尝试创建
            try (Connection server = open(config, false); Statement statement = server.createStatement()) {
                String db = config.getDatabase().replace("`", "``");
                statement.execute("CREATE DATABASE IF NOT EXISTS `" + db
                        + "` CHARACTER SET utf8mb4");
            } catch (SQLException createError) {
                throw new SQLException("无法连接或创建 MySQL 数据库 `" + config.getDatabase()
                        + "`：请确认数据库已存在且当前 MySQL 用户具有访问权限（" + createError.getMessage() + "）",
                        createError);
            }
            try (Connection connection = open(config, true);
                    Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery("SELECT 1")) {
                rs.next();
            }
        }
    }

    static void prepare(DesktopConfig config, Consumer<String> progress) throws Exception {
        ensureDatabase(config);
        int tableCount = countTables(config);
        if (tableCount == 0) {
            if (config.isAutoSeed()) {
                progress.accept("检测到空数据库，正在首次导入演示数据（约 586 KB）…");
                importBundledDemoData(config);
                progress.accept("演示数据导入完成");
            } else {
                progress.accept("数据库为空，将由 Flyway 自动建表（未导入演示账号）");
            }
            return;
        }
        progress.accept("检测到数据库已有 " + tableCount + " 张表，跳过演示数据导入");
    }

    private static int countTables(DesktopConfig config) throws SQLException {
        String sql = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ?";
        try (Connection connection = open(config, true);
                PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, config.getDatabase());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static void importBundledDemoData(DesktopConfig config) throws Exception {
        ClassPathResource resource = new ClassPathResource("desktop/oa-full-demo.sql");
        if (!resource.exists()) {
            throw new IllegalStateException("未找到内置演示数据脚本 desktop/oa-full-demo.sql，请使用桌面打包构建");
        }
        try (Connection connection = open(config, true)) {
            connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS=0");
                statement.execute("SET UNIQUE_CHECKS=0");
                statement.execute("SET NAMES utf8mb4");
            }
            try {
                ScriptUtils.executeSqlScript(connection,
                        new EncodedResource(resource, StandardCharsets.UTF_8));
            } finally {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("SET FOREIGN_KEY_CHECKS=1");
                    statement.execute("SET UNIQUE_CHECKS=1");
                } catch (SQLException ignored) {
                    // 恢复会话变量失败不影响已导入的数据，连接即将关闭
                }
            }
        }
    }

    private static Connection open(DesktopConfig config, boolean withDatabase) throws SQLException {
        return DriverManager.getConnection(config.jdbcUrl(withDatabase), config.getUsername(), config.getPassword());
    }
}