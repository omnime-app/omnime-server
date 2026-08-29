package com.jaeychoi.omnime.app.api.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.MaintenanceProperties;
import com.jaeychoi.omnime.app.api.controller.ApiExceptionHandler.ErrorResponse;

import lombok.RequiredArgsConstructor;

/**
 * 점검 모드일 때 {@code /v1/**} 요청을 인증·컨트롤러·저장소에 닿기 전에 503으로 끊는다. {@code MaintenanceConfig}가
 * 필터 체인 맨 앞에 걸어 두므로 점검 중에는 Postgres도 Redis도 건드리지 않는다.
 *
 * <p>{@code /actuator/**}는 막지 않는다. 점검 중에 모니터링까지 어두워지면 서버가 살아 있는지조차 알
 * 수 없다. {@code /v3/api-docs}도 마찬가지로 그대로 둔다 — 코드에서 생성되는 정적 스펙이라 저장소를
 * 건드리지 않고, 운영에서 닫으려면 이미 {@code springdoc.api-docs.enabled}가 있다.
 *
 * <p>본문은 {@link ErrorResponse}다. 클라이언트가 오류 디코더를 하나만 갖고 있으므로 점검이라고
 * 다른 모양을 내려보내지 않는다.
 */
@RequiredArgsConstructor
public class MaintenanceFilter extends OncePerRequestFilter {

    private static final String API_PATH_PREFIX = "/v1/";

    private final MaintenanceProperties properties;
    private final ObjectMapper objectMapper;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.enabled() || !request.getRequestURI().startsWith(API_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(
                HttpHeaders.RETRY_AFTER, String.valueOf(properties.retryAfter().toSeconds()));
        objectMapper.writeValue(
                response.getOutputStream(), ErrorResponse.of(HttpStatus.SERVICE_UNAVAILABLE, properties.message()));
    }
}
