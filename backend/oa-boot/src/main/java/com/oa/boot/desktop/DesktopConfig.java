package com.oa.boot.desktop;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;

/**
 * 桌面启动器配置（MySQL 连接、端口、首次演示数据导入、JWT 密钥、本地附件目录）。
 *
 * <p>配置文件默认保存在 {@code %APPDATA%\OA-Desktop\oa-desktop.properties}（非 Windows 下为
 * {@code ~/.oa-desktop/oa-desktop.properties}）；可通过 JVM 属性 {@code -Doa.desktop.config=...}
 * 指定其它路径。JAR 同目录的 {@code oa-desktop.properties} 可作为只读默认值来源。</p>
 */
final class DesktopConfig {

    private static final String APP_DIR = "OA-Desktop";

    private String host = "127.0.0.1";
    private int port = 3306;
    private String database = "oa";
    private String username = "oa";
    private String password = "";
    private int serverPort = 8088;
    private boolean autoSeed = true;
    private String storageDir = defaultStorageDir().toString();
    private String jwtSecret = "";

    private final Path configPath;

    private DesktopConfig(Path configPath) {
        this.configPath = configPath;
    }

    static DesktopConfig load() {
        Path path = resolveConfigPath();
        DesktopConfig config = new DesktopConfig(path);
        config.applyDefaultsFromJarDirectory();
        config.loadProperties(path);
        return config;
    }

    private static Path resolveConfigPath() {
        String override = System.getProperty("oa.desktop.config", "").trim();
        if (!override.isEmpty()) {
            return Paths.get(override).toAbsolutePath().normalize();
        }
        return appDataDir().resolve("oa-desktop.properties");
    }

    static Path appDataDir() {
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) {
            return Paths.get(appData, APP_DIR).toAbsolutePath().normalize();
        }
        return Paths.get(System.getProperty("user.home"), "." + APP_DIR.toLowerCase()).toAbsolutePath().normalize();
    }

    private static Path defaultStorageDir() {
        return appDataDir().resolve("storage");
    }

    private void applyDefaultsFromJarDirectory() {
        // Spring Boot 4 可执行 JAR 的 CodeSource 可能是 jar:nested: URI，不能直接 Paths.get(uri)；
        // 优先使用启动脚本传入的应用目录，其次从 java.class.path 与当前工作目录查找 JAR 同目录配置。
        Set<Path> candidateDirs = new LinkedHashSet<>();
        String explicitDir = System.getProperty("oa.desktop.app-dir", "").trim();
        if (!explicitDir.isEmpty()) {
            try {
                candidateDirs.add(Paths.get(explicitDir).toAbsolutePath().normalize());
            } catch (Exception ignored) {
                // 忽略无效的显式目录
            }
        }
        String classPath = System.getProperty("java.class.path", "");
        for (String entry : classPath.split(File.pathSeparator)) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            try {
                Path path = Paths.get(entry).toAbsolutePath().normalize();
                String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase();
                if (name.endsWith(".jar") && path.getParent() != null) {
                    candidateDirs.add(path.getParent());
                }
            } catch (Exception ignored) {
                // 忽略不可解析的 classpath 项
            }
        }
        try {
            Path jar = Paths.get(OaDesktopLauncher.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            Path dir = Files.isDirectory(jar) ? jar : jar.getParent();
            if (dir != null) {
                candidateDirs.add(dir.toAbsolutePath().normalize());
            }
        } catch (Exception ignored) {
            // Spring Boot fat JAR 可能是嵌套 URI，继续使用上面的候选目录
        }
        try {
            candidateDirs.add(Paths.get("").toAbsolutePath().normalize());
        } catch (Exception ignored) {
            // 忽略
        }
        for (Path dir : candidateDirs) {
            try {
                Path besideJar = dir.resolve("oa-desktop.properties");
                if (Files.isRegularFile(besideJar)) {
                    loadProperties(besideJar);
                    return;
                }
            } catch (Exception ignored) {
                // 尝试下一个候选目录
            }
        }
    }

    private void loadProperties(Path path) {
        if (!Files.isRegularFile(path)) {
            return;
        }
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException ex) {
            throw new IllegalStateException("读取配置文件失败：" + path + "（" + ex.getMessage() + "）", ex);
        }
        host = props.getProperty("db.host", host).trim();
        port = parseInt(props.getProperty("db.port"), port);
        database = props.getProperty("db.name", database).trim();
        username = props.getProperty("db.username", username).trim();
        password = props.getProperty("db.password", password);
        serverPort = parseInt(props.getProperty("server.port"), serverPort);
        autoSeed = Boolean.parseBoolean(props.getProperty("auto.seed", String.valueOf(autoSeed)).trim());
        String dir = props.getProperty("storage.dir", storageDir).trim();
        if (!dir.isEmpty()) {
            storageDir = dir;
        }
        jwtSecret = props.getProperty("jwt.secret", jwtSecret).trim();
    }

    void save() {
        Properties props = new Properties();
        props.setProperty("db.host", host);
        props.setProperty("db.port", String.valueOf(port));
        props.setProperty("db.name", database);
        props.setProperty("db.username", username);
        props.setProperty("db.password", password == null ? "" : password);
        props.setProperty("server.port", String.valueOf(serverPort));
        props.setProperty("auto.seed", String.valueOf(autoSeed));
        props.setProperty("storage.dir", storageDir);
        props.setProperty("jwt.secret", jwtSecret);
        try {
            if (configPath.getParent() != null) {
                Files.createDirectories(configPath.getParent());
            }
            try (Writer writer = Files.newBufferedWriter(configPath, StandardCharsets.UTF_8)) {
                props.store(writer, "OA desktop launcher config (local only)");
            }
        } catch (IOException ex) {
            throw new IllegalStateException("保存配置文件失败：" + configPath + "（" + ex.getMessage() + "）", ex);
        }
    }

    void ensureJwtSecret() {
        if (jwtSecret != null && jwtSecret.getBytes(StandardCharsets.UTF_8).length >= 32) {
            return;
        }
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        jwtSecret = Base64.getEncoder().encodeToString(bytes);
    }

    Path logFile() {
        return configPath.getParent() == null
                ? appDataDir().resolve("logs").resolve("oa-desktop.log")
                : configPath.getParent().resolve("logs").resolve("oa-desktop.log");
    }

    Path storagePath() {
        return Paths.get(storageDir).toAbsolutePath().normalize();
    }

    String jdbcUrl(boolean withDatabase) {
        StringBuilder url = new StringBuilder("jdbc:mysql://")
                .append(host).append(':').append(port).append('/');
        if (withDatabase) {
            url.append(database);
        }
        url.append("?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai")
                .append("&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true")
                .append("&connectTimeout=5000&socketTimeout=120000");
        return url.toString();
    }

    String databaseValidationError() {
        if (host == null || host.isBlank()) {
            return "MySQL 主机不能为空";
        }
        if (port < 1 || port > 65535) {
            return "MySQL 端口必须在 1–65535 之间";
        }
        if (database == null || !database.matches("[A-Za-z0-9_]+")) {
            return "数据库名仅支持字母、数字和下划线";
        }
        if (username == null || username.isBlank()) {
            return "MySQL 用户名不能为空";
        }
        if (serverPort < 1 || serverPort > 65535) {
            return "系统访问端口必须在 1–65535 之间";
        }
        return null;
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    String getHost() {
        return host;
    }

    void setHost(String host) {
        this.host = host == null ? "" : host.trim();
    }

    int getPort() {
        return port;
    }

    void setPort(int port) {
        this.port = port;
    }

    String getDatabase() {
        return database;
    }

    void setDatabase(String database) {
        this.database = database == null ? "" : database.trim();
    }

    String getUsername() {
        return username;
    }

    void setUsername(String username) {
        this.username = username == null ? "" : username.trim();
    }

    String getPassword() {
        return password;
    }

    void setPassword(String password) {
        this.password = password == null ? "" : password;
    }

    int getServerPort() {
        return serverPort;
    }

    void setServerPort(int serverPort) {
        this.serverPort = serverPort;
    }

    boolean isAutoSeed() {
        return autoSeed;
    }

    void setAutoSeed(boolean autoSeed) {
        this.autoSeed = autoSeed;
    }

    String getStorageDir() {
        return storageDir;
    }

    void setStorageDir(String storageDir) {
        this.storageDir = storageDir == null || storageDir.isBlank()
                ? defaultStorageDir().toString()
                : storageDir.trim();
    }

    String getJwtSecret() {
        return jwtSecret;
    }

    Path getConfigPath() {
        return configPath;
    }
}