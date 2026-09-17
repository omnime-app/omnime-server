package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.jaeychoi.omnime.domain.analytics.RecordUserActivity;

class UserActivityFilterTest {

    private static final String USER_ID = "0199a1c2-0000-7000-8000-000000000001";

    private final List<UUID> recorded = new ArrayList<>();
    private final UserActivityFilter filter = new UserActivityFilter(new RecordUserActivity(
            (userId, day) -> recorded.add(userId), Clock.fixed(Instant.parse("2026-09-17T10:00:00Z"), ZoneOffset.UTC)));

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("사용자 API에 인증된 요청이 오면 그 사용자를 활성으로 적고 요청은 그대로 흘려보낸다")
    void recordsTheAuthenticatedUserAndPassesTheRequestOn() throws Exception {
        authenticateAs(USER_ID);
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/schedules"), new MockHttpServletResponse(), chain);

        assertThat(recorded).containsExactly(UUID.fromString(USER_ID));
        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("관리 콘솔 요청의 토큰은 관리자라 세지 않는다")
    void ignoresAdminConsoleRequests() throws Exception {
        authenticateAs(USER_ID);

        filter.doFilter(
                new MockHttpServletRequest("GET", "/admin/v1/overview"),
                new MockHttpServletResponse(),
                new MockFilterChain());

        assertThat(recorded).isEmpty();
    }

    @Test
    @DisplayName("인증되지 않은 요청과 사용자 id가 아닌 토큰은 세지 않는다")
    void ignoresAnonymousRequestsAndMalformedSubjects() throws Exception {
        filter.doFilter(
                new MockHttpServletRequest("POST", "/v1/auth/refresh"),
                new MockHttpServletResponse(),
                new MockFilterChain());
        authenticateAs("not-a-uuid");
        filter.doFilter(
                new MockHttpServletRequest("GET", "/v1/me"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(recorded).isEmpty();
    }

    private static void authenticateAs(String subject) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }
}
