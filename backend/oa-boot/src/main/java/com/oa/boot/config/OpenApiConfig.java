package com.oa.boot.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j / OpenAPI 3 文档配置。
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI oaOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("OA 工作流协同办公系统 API")
                        .description("企业级 OA 工作流协同办公系统后端接口文档，统一接口前缀 /api/v1。"
                                + "除健康检查、登录与刷新令牌外，其余接口需携带 Bearer 访问令牌；"
                                + "按钮级权限通过 Spring Security @PreAuthorize + hasAuthority('权限标识') 校验。")
                        .version("v0.15.0")
                        .contact(new Contact().name("OA Team"))
                        .license(new License().name("Proprietary")))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("登录接口返回的 accessToken，填入后以 Authorization: Bearer &lt;token&gt; 访问")));
    }
}