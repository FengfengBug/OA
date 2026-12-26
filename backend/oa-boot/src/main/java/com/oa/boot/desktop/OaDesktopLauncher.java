package com.oa.boot.desktop;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JProgressBar;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

import com.oa.OaApplication;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * OA 桌面单 JAR 启动器。
 *
 * <p>双击 {@code 启动OA系统.bat} 或执行 {@code java -jar oa-desktop.jar --desktop}：
 * 弹出配置窗口输入 MySQL 连接信息，测试连接后启动内嵌 Spring Boot + 前端页面，并自动打开浏览器。
 * 空库首次启动默认自动导入内置演示数据（账号 admin / OaDemo@2026）。</p>
 *
 * <p>桌面模式（{@code desktop} profile）使用内存令牌/流程锁与本地目录存储附件，
 * 不依赖 Redis 与 MinIO，仅需一个可连接的 MySQL 数据库。</p>
 */
public final class OaDesktopLauncher {

    private OaDesktopLauncher() {
    }

    public static boolean isDesktopRequested(String[] args) {
        if (args == null) {
            return false;
        }
        return Arrays.asList(args).contains("--desktop") || Arrays.asList(args).contains("--desktop-auto");
    }

    public static void launch(String[] args) {
        boolean auto = args != null && Arrays.asList(args).contains("--desktop-auto");
        if (auto) {
            runAuto();
            return;
        }
        System.setProperty("java.awt.headless", "false");
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // 使用默认 Swing 外观
        }
        SwingUtilities.invokeLater(() -> {
            try {
                DesktopConfig config = DesktopConfig.load();
                new DesktopWindow(config).setVisible(true);
            } catch (Exception ex) {
                showError(null, "启动器初始化失败", ex);
            }
        });
    }

    /**
     * 无界面自动启动模式（用于命令行验证或自动化运维）：
     * 读取配置文件 → 准备 MySQL → 启动内嵌服务 → 保持运行直到进程退出。
     */
    private static void runAuto() {
        System.setProperty("java.awt.headless", "true");
        DesktopConfig config = DesktopConfig.load();
        String validation = config.databaseValidationError();
        if (validation != null) {
            throw new IllegalStateException(validation);
        }
        config.ensureJwtSecret();
        try {
            ensureLogDir(config);
            DesktopDatabase.prepare(config, msg -> System.out.println("[OA桌面版] " + msg));
            int port = findFreePort(config.getServerPort());
            if (port != config.getServerPort()) {
                System.out.println("[OA桌面版] 端口 " + config.getServerPort() + " 被占用，改用 " + port);
            }
            System.out.println("[OA桌面版] MySQL " + config.getHost() + ":" + config.getPort()
                    + "/" + config.getDatabase() + "，启动服务 http://localhost:" + port);
            SpringApplication app = new SpringApplication(OaApplication.class);
            app.setWebApplicationType(WebApplicationType.SERVLET);
            app.setHeadless(true);
            ConfigurableApplicationContext context = app.run(buildSpringArgs(config, port).toArray(String[]::new));
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try {
                    context.close();
                } catch (Exception ignored) {
                    // 退出阶段忽略关闭异常
                }
            }));
            System.out.println("[OA桌面版] READY http://localhost:" + port);
        } catch (Exception ex) {
            throw new IllegalStateException("OA 桌面版启动失败：" + rootMessage(ex), ex);
        }
    }

    private static List<String> buildSpringArgs(DesktopConfig config, int port) {
        List<String> args = new ArrayList<>();
        args.add("--server.port=" + port);
        args.add("--spring.datasource.url=" + config.jdbcUrl(true));
        args.add("--spring.datasource.username=" + config.getUsername());
        args.add("--spring.datasource.password=" + config.getPassword());
        args.add("--spring.profiles.active=desktop");
        args.add("--oa.desktop.enabled=true");
        args.add("--oa.desktop.storage-dir=" + config.storagePath());
        args.add("--oa.security.jwt.secret=" + config.getJwtSecret());
        args.add("--spring.datasource.hikari.maximum-pool-size=5");
        args.add("--spring.datasource.hikari.minimum-idle=2");
        args.add("--logging.file.name=" + config.logFile());
        args.add("--spring.main.banner-mode=off");
        return args;
    }

    private static void ensureLogDir(DesktopConfig config) throws Exception {
        Files.createDirectories(config.logFile().getParent());
    }

    private static int findFreePort(int preferred) throws Exception {
        for (int port = preferred; port <= preferred + 50; port++) {
            if (isPortFree(port)) {
                return port;
            }
        }
        throw new IllegalStateException("端口 " + preferred + "–" + (preferred + 50) + " 均被占用，无法启动");
    }

    private static boolean isPortFree(int port) {
        try (java.net.ServerSocket socket = new java.net.ServerSocket()) {
            socket.setReuseAddress(false);
            socket.bind(new java.net.InetSocketAddress("127.0.0.1", port));
        } catch (Exception ex) {
            return false;
        }
        // Windows 上 Docker/Nginx 等可能仅监听 IPv6 回环（[::1]），需额外探测避免浏览器仍访问到旧服务
        try (java.net.Socket probe = new java.net.Socket()) {
            probe.connect(new java.net.InetSocketAddress("::1", port), 200);
            return false;
        } catch (Exception ignored) {
            return true;
        }
    }

    /**
     * 仅当目标端口运行的是“桌面单 JAR 模式”的同款 OA 时才复用；Docker/Nginx 版本或其它服务占用端口时，
     * 启动器会继续寻找下一个空闲端口启动独立桌面实例。
     */
    private static boolean isDesktopOaHealthy(int port) {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(800)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/health"))
                    .timeout(Duration.ofMillis(1200))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode() == 200
                    && response.body().contains("\"service\":\"oa\"")
                    && response.body().contains("\"desktop\":true");
        } catch (Exception ex) {
            return false;
        }
    }

    private static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception ignored) {
            // 回退到 Windows rundll32
        }
        try {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (Exception ex) {
            showMessage(null, "无法自动打开浏览器，请手动访问：" + url, true);
        }
    }

    private static String rootMessage(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        Throwable current = error;
        while ((current instanceof ExecutionException
                || current instanceof java.util.concurrent.CompletionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        String message = current.getMessage();
        if (message == null || message.isBlank()) {
            message = current.getClass().getSimpleName();
        }
        return message;
    }

    private static void showMessage(java.awt.Component parent, String message, boolean error) {
        int type = error ? JOptionPane.ERROR_MESSAGE : JOptionPane.INFORMATION_MESSAGE;
        JOptionPane.showMessageDialog(parent, message, error ? "OA 协同办公系统" : "提示", type);
    }

    private static void showError(java.awt.Component parent, String title, Throwable error) {
        String message = rootMessage(error);
        if (error instanceof IllegalStateException && error.getCause() != null) {
            message = error.getMessage() + "\n\n详细原因：" + rootMessage(error.getCause());
        }
        JOptionPane.showMessageDialog(parent, message, title, JOptionPane.ERROR_MESSAGE);
    }

    private static final class StartResult {
        private final ConfigurableApplicationContext context;
        private final String url;
        private final boolean existing;

        private StartResult(ConfigurableApplicationContext context, String url, boolean existing) {
            this.context = context;
            this.url = url;
            this.existing = existing;
        }
    }

    private static final class DesktopWindow extends JFrame {

        private final JTextField hostField = new JTextField(18);
        private final JTextField portField = new JTextField(8);
        private final JTextField databaseField = new JTextField(18);
        private final JTextField usernameField = new JTextField(18);
        private final JPasswordField passwordField = new JPasswordField(18);
        private final JCheckBox autoSeedBox = new JCheckBox("空库首次启动时自动导入演示数据（账号 admin / OaDemo@2026）");
        private final JLabel statusLabel = new JLabel("请确认 MySQL 已启动，填写连接信息后点击“启动 OA 系统”。");
        private final JProgressBar progressBar = new JProgressBar();
        private final JButton testButton = new JButton("测试连接");
        private final JButton startButton = new JButton("启动 OA 系统");
        private final JButton openButton = new JButton("打开浏览器");
        private final JButton exitButton = new JButton("退出");

        private ConfigurableApplicationContext context;
        private String runningUrl;
        private boolean busy;

        private DesktopWindow(DesktopConfig config) {
            super("OA 协同办公系统 · 桌面启动器");
            setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            setMinimumSize(new Dimension(600, 470));
            setLocationRelativeTo(null);

            hostField.setText(config.getHost());
            portField.setText(String.valueOf(config.getPort()));
            databaseField.setText(config.getDatabase());
            usernameField.setText(config.getUsername());
            passwordField.setText(config.getPassword());
            autoSeedBox.setSelected(config.isAutoSeed());
            autoSeedBox.setOpaque(false);

            JPanel root = new JPanel(new BorderLayout(0, 14));
            root.setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));
            root.setBackground(Color.WHITE);

            JPanel header = new JPanel(new BorderLayout(0, 4));
            header.setOpaque(false);
            JLabel title = new JLabel("OA 协同办公系统");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
            JLabel subtitle = new JLabel("单程序桌面版 · 前端与后端已内嵌，只需连接 MySQL 数据库");
            subtitle.setForeground(new Color(90, 98, 110));
            header.add(title, BorderLayout.NORTH);
            header.add(subtitle, BorderLayout.SOUTH);
            root.add(header, BorderLayout.NORTH);

            JPanel form = new JPanel(new GridBagLayout());
            form.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(6, 0, 6, 10);
            c.anchor = GridBagConstraints.WEST;
            c.gridx = 0;
            c.gridy = 0;
            form.add(label("MySQL 主机"), c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            form.add(hostField, c);
            c.gridx = 2;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            c.insets = new Insets(6, 12, 6, 0);
            form.add(label("端口"), c);
            c.gridx = 3;
            c.insets = new Insets(6, 0, 6, 0);
            form.add(portField, c);

            addRow(form, 1, "数据库名", databaseField);
            addRow(form, 2, "用户名", usernameField);
            addRow(form, 3, "密码", passwordField);

            c.gridx = 0;
            c.gridy = 4;
            c.gridwidth = 4;
            c.insets = new Insets(8, 0, 4, 0);
            c.fill = GridBagConstraints.HORIZONTAL;
            form.add(autoSeedBox, c);

            JLabel hint = new JLabel("<html><span style='color:#667085'>默认访问地址 http://localhost:8088；若端口被占用会自动切换端口。"
                    + "<br>配置与本地上传附件保存在当前 Windows 用户的应用数据目录（%APPDATA%\\OA-Desktop）。</span></html>");
            hint.setFont(hint.getFont().deriveFont(12f));
            c.gridy = 5;
            c.insets = new Insets(0, 0, 2, 0);
            form.add(hint, c);
            root.add(form, BorderLayout.CENTER);

            JPanel footer = new JPanel(new BorderLayout(0, 10));
            footer.setOpaque(false);
            JPanel statusPanel = new JPanel(new BorderLayout(0, 6));
            statusPanel.setOpaque(false);
            statusLabel.setForeground(new Color(52, 64, 84));
            progressBar.setIndeterminate(false);
            progressBar.setVisible(false);
            statusPanel.add(statusLabel, BorderLayout.NORTH);
            statusPanel.add(progressBar, BorderLayout.SOUTH);
            footer.add(statusPanel, BorderLayout.NORTH);

            JPanel buttons = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
            buttons.setOpaque(false);
            openButton.setEnabled(false);
            testButton.addActionListener(e -> testConnection());
            startButton.addActionListener(e -> startSystem());
            openButton.addActionListener(e -> {
                if (runningUrl != null) {
                    openBrowser(runningUrl);
                }
            });
            exitButton.addActionListener(e -> confirmExit());
            buttons.add(testButton);
            buttons.add(startButton);
            buttons.add(openButton);
            buttons.add(exitButton);
            footer.add(buttons, BorderLayout.SOUTH);
            root.add(footer, BorderLayout.SOUTH);

            setContentPane(root);
            pack();
            setLocationRelativeTo(null);
            addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosing(WindowEvent e) {
                    confirmExit();
                }
            });
        }

        private static JLabel label(String text) {
            return new JLabel(text);
        }

        private static void addRow(JPanel panel, int row, String labelText, java.awt.Component field) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = row;
            c.insets = new Insets(6, 0, 6, 10);
            c.anchor = GridBagConstraints.WEST;
            panel.add(new JLabel(labelText), c);
            c.gridx = 1;
            c.gridwidth = 3;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(6, 0, 6, 0);
            panel.add(field, c);
        }

        private DesktopConfig readConfig() {
            DesktopConfig config = DesktopConfig.load();
            config.setHost(hostField.getText());
            try {
                config.setPort(Integer.parseInt(portField.getText().trim()));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("MySQL 端口必须是数字");
            }
            config.setDatabase(databaseField.getText());
            config.setUsername(usernameField.getText());
            config.setPassword(new String(passwordField.getPassword()));
            config.setAutoSeed(autoSeedBox.isSelected());
            return config;
        }

        private void setBusy(boolean busy, String status) {
            this.busy = busy;
            hostField.setEnabled(!busy);
            portField.setEnabled(!busy);
            databaseField.setEnabled(!busy);
            usernameField.setEnabled(!busy);
            passwordField.setEnabled(!busy);
            autoSeedBox.setEnabled(!busy);
            testButton.setEnabled(!busy);
            startButton.setEnabled(!busy && context == null);
            progressBar.setVisible(busy);
            progressBar.setIndeterminate(busy);
            if (status != null) {
                statusLabel.setText(status);
            }
            setCursor(busy ? Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR) : Cursor.getDefaultCursor());
        }

        private void testConnection() {
            DesktopConfig config;
            try {
                config = readConfig();
            } catch (Exception ex) {
                showMessage(this, ex.getMessage(), true);
                return;
            }
            String err = config.databaseValidationError();
            if (err != null) {
                showMessage(this, err, true);
                return;
            }
            setBusy(true, "正在连接 MySQL 并检查数据库…");
            new SwingWorker<String, Void>() {
                @Override
                protected String doInBackground() throws Exception {
                    return DesktopDatabase.testConnection(config);
                }

                @Override
                protected void done() {
                    setBusy(false, null);
                    try {
                        String version = get();
                        statusLabel.setText("连接成功：MySQL " + version + "，数据库 `" + config.getDatabase() + "` 可用");
                        showMessage(DesktopWindow.this, "连接成功！\nMySQL 版本：" + version
                                + "\n数据库：" + config.getDatabase(), false);
                    } catch (Exception ex) {
                        statusLabel.setText("连接失败，请检查主机、端口、用户名和密码。");
                        showError(DesktopWindow.this, "MySQL 连接失败", ex);
                    }
                }
            }.execute();
        }

        private void startSystem() {
            DesktopConfig config;
            try {
                config = readConfig();
            } catch (Exception ex) {
                showMessage(this, ex.getMessage(), true);
                return;
            }
            String err = config.databaseValidationError();
            if (err != null) {
                showMessage(this, err, true);
                return;
            }
            int desiredPort = config.getServerPort();
            if (isDesktopOaHealthy(desiredPort)) {
                runningUrl = "http://localhost:" + desiredPort;
                statusLabel.setText("检测到桌面版 OA 已在运行：" + runningUrl);
                openButton.setEnabled(true);
                startButton.setEnabled(false);
                openBrowser(runningUrl);
                return;
            }
            setBusy(true, "正在检查数据库并启动系统，请稍候…");
            new SwingWorker<StartResult, String>() {
                @Override
                protected StartResult doInBackground() throws Exception {
                    try {
                        config.ensureJwtSecret();
                        ensureLogDir(config);
                        DesktopDatabase.prepare(config, this::publish);
                        config.save();
                        int port = findFreePort(desiredPort);
                        if (port != desiredPort) {
                            publish("端口 " + desiredPort + " 被占用，改用端口 " + port);
                        }
                        SpringApplication app = new SpringApplication(OaApplication.class);
                        app.setWebApplicationType(WebApplicationType.SERVLET);
                        app.setHeadless(false);
                        ConfigurableApplicationContext ctx = app.run(buildSpringArgs(config, port).toArray(String[]::new));
                        return new StartResult(ctx, "http://localhost:" + port, false);
                    } catch (Exception ex) {
                        throw ex;
                    }
                }

                @Override
                protected void process(List<String> chunks) {
                    if (!chunks.isEmpty()) {
                        statusLabel.setText(chunks.get(chunks.size() - 1));
                    }
                }

                @Override
                protected void done() {
                    try {
                        StartResult result = get();
                        context = result.context;
                        runningUrl = result.url;
                        setBusy(false, "系统已启动：" + runningUrl);
                        startButton.setEnabled(false);
                        openButton.setEnabled(true);
                        exitButton.setText("停止并退出");
                        openBrowser(runningUrl);
                        showMessage(DesktopWindow.this,
                                "OA 协同办公系统已启动！\n访问地址：" + runningUrl
                                        + "\n演示账号：admin （或 dev1 等）\n统一演示密码：OaDemo@2026"
                                        + "\n\n关闭本窗口或点击“停止并退出”将停止服务。", false);
                    } catch (Exception ex) {
                        setBusy(false, "启动失败，请查看错误提示或日志：" + config.logFile());
                        startButton.setEnabled(true);
                        showError(DesktopWindow.this, "OA 系统启动失败", ex);
                    }
                }
            }.execute();
        }

        private void confirmExit() {
            if (busy) {
                showMessage(this, "系统正在启动或测试连接，请稍候再退出。", false);
                return;
            }
            if (context != null) {
                int choice = JOptionPane.showConfirmDialog(this, "退出将停止 OA 协同办公系统，确定退出吗？",
                        "确认退出", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                if (choice != JOptionPane.YES_OPTION) {
                    return;
                }
            }
            exitButton.setEnabled(false);
            ConfigurableApplicationContext ctx = context;
            if (ctx == null) {
                dispose();
                System.exit(0);
                return;
            }
            statusLabel.setText("正在停止系统…");
            Thread shutdown = new Thread(() -> {
                try {
                    ctx.close();
                } catch (Exception ignored) {
                    // 退出阶段忽略异常
                } finally {
                    System.exit(0);
                }
            }, "oa-desktop-shutdown");
            shutdown.setDaemon(false);
            shutdown.start();
        }
    }
}