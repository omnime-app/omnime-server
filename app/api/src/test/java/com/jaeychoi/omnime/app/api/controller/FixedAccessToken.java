package com.jaeychoi.omnime.app.api.controller;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.core.MethodParameter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 정해진 사용자로 로그인한 것처럼 {@code @AuthenticationPrincipal Jwt}를 채워 넣는다. standalone MockMvc는
 * 시큐리티 필터를 태우지 않으므로 컨트롤러가 사용자 id를 읽는 자리를 이 대역이 대신 메운다.
 */
record FixedAccessToken(UUID userId, Instant issuedAt) implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return Jwt.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer container,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        return Jwt.withTokenValue("access")
                .header("alg", "HS256")
                .subject(userId.toString())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(Duration.ofMinutes(30)))
                .build();
    }
}
