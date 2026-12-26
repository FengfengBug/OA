package com.oa;

import com.oa.boot.desktop.OaDesktopLauncher;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * OA 工作流协同办公系统启动类。
 */
@SpringBootApplication
public class OaApplication {

    public static void main(String[] args) {
        if (OaDesktopLauncher.isDesktopRequested(args)) {
            OaDesktopLauncher.launch(args);
            return;
        }
        SpringApplication.run(OaApplication.class, args);
    }
}