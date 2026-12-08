package com.shunyalink.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The title page of the OpenAPI docs. No licence is named: the repository has none yet, so naming one here would be a claim
 * the code doesn't make.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI shunyalinkOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("ShunyaLink API")
                        .description("Short links that are checked when they're made and again every 6 hours, with bio pages "
                                + "and coding profiles. Send the token from /api/v1/auth/login as a Bearer token.")
                        .version("v1")
                        .contact(new Contact()
                                .name("ShunyaLink")
                                .url("https://github.com/madhavthesiya/shunyalink")))
                .addSecurityItem(new SecurityRequirement().addList("Bearer Authentication"))
                .components(new Components()
                        .addSecuritySchemes("Bearer Authentication", createAPIKeyScheme()));
    }

    private SecurityScheme createAPIKeyScheme() {
        return new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .bearerFormat("JWT")
                .scheme("bearer");
    }
}
