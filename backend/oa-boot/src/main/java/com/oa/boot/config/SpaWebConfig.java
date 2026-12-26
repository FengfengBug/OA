package com.oa.boot.config;

import java.io.IOException;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 单 JAR 桌面模式的前端静态资源与 SPA 路由回退配置。
 *
 * <p>当 {@code desktop-package} Maven Profile 将 {@code frontend/dist} 打入
 * {@code classpath:/static/} 后，直接访问 {@code /login}、{@code /dashboard} 等前端路由时
 * 回退到 {@code index.html}；{@code /api/**}、Knife4j/OpenAPI 文档路径以及带扩展名的静态资源缺失仍返回 404，
 * 不影响既有 API 与文档端点。</p>
 */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        if (resourcePath == null || resourcePath.isEmpty()) {
                            ClassPathResource index = new ClassPathResource("static/index.html");
                            return index.exists() ? index : null;
                        }
                        Resource requested = location.createRelative(resourcePath);
                        if (requested.exists() && requested.isReadable()) {
                            return requested;
                        }
                        if (isSpaRoute(resourcePath)) {
                            ClassPathResource index = new ClassPathResource("static/index.html");
                            return index.exists() ? index : null;
                        }
                        return null;
                    }
                });
    }

    private static boolean isSpaRoute(String resourcePath) {
        if (resourcePath == null || resourcePath.isEmpty()) {
            return false;
        }
        if (resourcePath.startsWith("api/")
                || resourcePath.startsWith("v3/")
                || resourcePath.startsWith("webjars/")
                || resourcePath.startsWith("swagger-ui/")
                || resourcePath.startsWith("doc.html")
                || resourcePath.equals("error")
                || resourcePath.startsWith("error/")
                || resourcePath.startsWith("assets/")
                || resourcePath.contains(".")) {
            return false;
        }
        return true;
    }
}