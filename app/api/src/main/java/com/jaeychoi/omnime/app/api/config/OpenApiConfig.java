package com.jaeychoi.omnime.app.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * 스펙 문서의 메타 정보와 인증 스킴.
 *
 * <p>기본값이 전역 인증이고, 공개 엔드포인트만 컨트롤러에서 {@code @SecurityRequirements}로
 * 비운다. 이 표시는 {@code SecurityConfiguration}의 permitAll 목록과 손으로 맞춰야 하는
 * 두 번째 자리다 — 공개 경로를 추가하면 양쪽을 함께 고쳐야 한다.
 */
@Configuration
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI omnimeOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Omnime API").version("v1").description("흩어진 일정 정보를 한 캘린더로 모으는 서비스의 백엔드 API."))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
