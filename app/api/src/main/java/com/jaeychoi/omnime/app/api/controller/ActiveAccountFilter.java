package com.jaeychoi.omnime.app.api.controller;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jaeychoi.omnime.domain.user.suspension.AccountStanding.Standing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 액세스 토큰의 주인이 <b>지금도 살아 있고 정지되지 않은 계정인지</b> 요청마다 본다. 탈퇴했으면 401, 정지됐으면 403
 * {@code ACCOUNT_SUSPENDED}다.
 *
 * <p>토큰은 서명과 만료만 보고 통과했었다. 그래서 탈퇴한 사람의 토큰이 만료(30분)까지 그대로 통해, 탈퇴 직후에도
 * 일정 목록을 읽고 카테고리와 일정을 만들 수 있었다(2026-09-23 경계값 시험). 탈퇴 뒤에 쓴 행은 30일 정리 대상과
 * 섞이고, 행동 이벤트에는 없는 사람이 섞인다. 리프레시는 이미 탈퇴를 보므로, 401을 받은 앱은 재발급에서 막혀
 * 로그아웃된다.
 *
 * <p><b>정지는 401이 아니다.</b> 401이면 앱이 재발급을 되풀이하고 로그아웃 화면으로 간다. 정지된 사람에게는 왜 막혔는지와 언제 풀리는지를
 * 보여 줘야 하므로 403에 코드와 풀리는 때({@code details[0].suspendedUntil}, 풀 때까지면 {@code null})를 싣는다. 다만 탈퇴와 기기
 * 토큰 지우기(로그아웃), 문의하기는 막지 않는다 — 계정을 지울 길과 운영자에게 닿을 길은 정지 중에도 열려 있어야 한다.
 *
 * <p>조회는 기본 키 둘이라 싸다. 사용자 API({@code /v1/})만 본다 — 관리 콘솔은 자기 세션을 따로 확인한다.
 */
@Slf4j
@RequiredArgsConstructor
public class ActiveAccountFilter extends OncePerRequestFilter {

    private static final String API_PATH_PREFIX = "/v1/";

    private final Function<UUID, Standing> standing;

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
            Standing found = userId == null ? new Standing.Gone() : standing.apply(userId);
            switch (found) {
                case Standing.Active active -> {}
                case Standing.Gone gone -> {
                    log.info("{} {} -> 401 account is not active", request.getMethod(), request.getRequestURI());
                    rejectGone(response);
                    return;
                }
                case Standing.Suspended suspended -> {
                    if (!openWhileSuspended(request)) {
                        log.info("{} {} -> 403 account is suspended", request.getMethod(), request.getRequestURI());
                        rejectSuspended(response, suspended);
                        return;
                    }
                }
            }
        }
        chain.doFilter(request, response);
    }

    /**
     * 정지 중에도 열어 두는 길 — 탈퇴, 기기 토큰 지우기(로그아웃), 문의하기, 내 신고 읽기. 정지 화면의 문의·신고함이 [신고] 칸을 그린다. 새
     * 신고는 막은 채로 둔다.
     */
    private static boolean openWhileSuspended(HttpServletRequest request) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        return ("DELETE".equals(method) && ("/v1/me".equals(path) || "/v1/me/device-tokens".equals(path)))
                || path.equals("/v1/inquiries")
                || path.startsWith("/v1/inquiries/")
                || ("GET".equals(method) && (path.equals("/v1/reports") || path.startsWith("/v1/reports/")));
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
    private static void rejectGone(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write("{\"timestamp\":\"" + Instant.now() + "\",\"status\":401,\"error\":\"Unauthorized\","
                        + "\"message\":\"The account is not active\"}");
    }

    /** 다른 오류와 같은 모양({@code ErrorResponse})에 코드와 풀리는 때를 싣는다. */
    private static void rejectSuspended(HttpServletResponse response, Standing.Suspended suspended) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        String until = suspended.until().map(at -> "\"" + at + "\"").orElse("null");
        response.getWriter()
                .write("{\"timestamp\":\"" + Instant.now() + "\",\"status\":403,\"error\":\"Forbidden\","
                        + "\"message\":\"운영 정책에 따라 이용이 제한된 계정이에요.\",\"code\":\"ACCOUNT_SUSPENDED\","
                        + "\"details\":[{\"suspendedUntil\":" + until + "}]}");
    }
}
