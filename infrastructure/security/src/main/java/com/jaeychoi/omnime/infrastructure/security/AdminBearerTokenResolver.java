package com.jaeychoi.omnime.infrastructure.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * 관리자 토큰을 {@code Authorization} 헤더 또는 세션 쿠키에서 읽는다.
 *
 * <p>브라우저는 쿠키로 온다 — 콘솔 코드에 토큰이 존재하지 않게 하려는 것이 목적이다. 헤더도 계속
 * 받는 이유는 사람이 아닌 호출(테스트, 운영 스크립트)에 브라우저가 없기 때문이다.
 *
 * <p>순서는 헤더가 먼저다. 헤더를 명시적으로 실었다면 그것이 의도다.
 */
final class AdminBearerTokenResolver implements BearerTokenResolver {

    private final BearerTokenResolver header = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        String fromHeader = header.resolve(request);
        if (fromHeader != null) {
            return fromHeader;
        }

        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (AdminSessionCookie.NAME.equals(cookie.getName())
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
