package com.jaeychoi.omnime.app.api.controller;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.jaeychoi.omnime.domain.analytics.RecordUserActivity;

import lombok.RequiredArgsConstructor;

/**
 * 사용자 API({@code /v1/**})에 인증된 요청이 오면 그 사용자를 오늘 활성으로 적는다. 앱 버전과 무관한
 * 활성 기준이 여기서 나온다 — 계측 이벤트는 계측이 들어간 빌드만 보내지만 인증된 요청은 모든 빌드가 보낸다.
 *
 * <p>보안 체인 <b>안쪽</b>에 선다. 바깥에서는 {@code SecurityContextHolder}가 이미 비어 있다
 * ({@code AuthenticatedUserFilter}와 같은 이유). 관리 콘솔({@code /admin/**})의 토큰은 관리자 id를 들고
 * 있으므로 세지 않는다.
 *
 * <p>쓰기는 사용자·UTC 날짜마다 한 번으로 {@link RecordUserActivity}가 줄인다. 요청마다 DB에 가지 않는다.
 */
@RequiredArgsConstructor
public class UserActivityFilter extends OncePerRequestFilter {

    private static final String API_PATH_PREFIX = "/v1/";

    private final RecordUserActivity recordUserActivity;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(API_PATH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && token.isAuthenticated()) {
            userIdOf(token).ifPresent(recordUserActivity::record);
        }
        chain.doFilter(request, response);
    }

    private static Optional<UUID> userIdOf(JwtAuthenticationToken token) {
        String subject = token.getToken().getSubject();
        if (subject == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(subject));
        } catch (IllegalArgumentException e) {
            // 형식이 어긋난 토큰의 판정은 컨트롤러의 AuthenticatedUserId가 한다. 여기서는 세지 않을 뿐이다.
            return Optional.empty();
        }
    }
}
