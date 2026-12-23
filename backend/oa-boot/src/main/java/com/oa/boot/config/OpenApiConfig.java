package com.oa.boot.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Knife4j / OpenAPI 3 文档配置。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI oaOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("OA 工作流协同办公系统 API")
                        .description("企业级 OA 工作流协同办公系统后端接口文档，统一接口前缀 /api/v1。")
                        .version("v0.1.0")
                        .contact(new Contact().name("OA Team"))
                        .license(new License().name("Proprietary")));
    }
}