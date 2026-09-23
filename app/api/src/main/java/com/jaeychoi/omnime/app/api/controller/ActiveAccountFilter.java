package com.jaeychoi.omnime.app.api.controller;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 액세스 토큰의 주인이 <b>지금도 살아 있는 계정인지</b> 요청마다 본다. 아니면 401이다.
 *
 * <p>토큰은 서명과 만료만 보고 통과했었다. 그래서 탈퇴한 사람의 토큰이 만료(30분)까지 그대로 통해, 탈퇴 직후에도
 * 일정 목록을 읽고 카테고리와 일정을 만들 수 있었다(2026-09-23 경계값 시험). 탈퇴 뒤에 쓴 행은 30일 정리 대상과
 * 섞이고, 행동 이벤트에는 없는 사람이 섞인다. 리프레시는 이미 탈퇴를 보므로, 401을 받은 앱은 재발급에서 막혀
 * 로그아웃된다.
 *
 * <p>조회는 기본 키 하나라 싸다. 사용자 API({@code /v1/})만 본다 — 관리 콘솔은 자기 세션을 따로 확인한다.
 */
@Slf4j
@RequiredArgsConstructor
public class ActiveAccountFilter extends OncePerRequestFilter {

    private static final String API_PATH_PREFIX = "/v1/";

    private final Predicate<UUID> isActive;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(API_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && token.isAuthenticated()) {
            UUID userId = userIdOf(token);
            if (userId == null || !isActive.test(userId)) {
                log.info("{} {} -> 401 account is not active", request.getMethod(), request.getRequestURI());
                reject(response);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static UUID userIdOf(JwtAuthenticationToken token) {
        String subject = token.getToken().getSubject();
        try {
            return subject == null ? null : UUID.fromString(subject);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 다른 401과 같은 오류 모양으로 답한다. 앱은 401 하나로 재발급을 시도한다. */
    private static void reject(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write("{\"timestamp\":\"" + Instant.now() + "\",\"status\":401,\"error\":\"Unauthorized\","
                        + "\"message\":\"The account is not active\"}");
    }
}
