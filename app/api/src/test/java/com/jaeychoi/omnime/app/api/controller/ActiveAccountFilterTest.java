package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.jaeychoi.omnime.domain.user.suspension.AccountStanding.Standing;

/**
 * 탈퇴한 사람의 토큰은 만료(30분)까지 그대로 통해, 탈퇴 직후에도 일정을 읽고 만들 수 있었다(2026-09-23 경계값 시험).
 */
class ActiveAccountFilterTest {

    private static final UUID ACTIVE = UUID.fromString("0199a1c2-0000-7000-8000-000000000001");
    private static final UUID WITHDRAWN = UUID.fromString("0199a1c2-0000-7000-8000-000000000002");

    private static final UUID SUSPENDED = UUID.fromString("0199a1c2-0000-7000-8000-000000000003");
    private static final Instant UNTIL = Instant.parse("2026-10-15T00:00:00Z");

    private final ActiveAccountFilter filter = new ActiveAccountFilter(userId -> {
        if (userId.equals(ACTIVE)) {
            return new Standing.Active();
        }
        if (userId.equals(SUSPENDED)) {
            return new Standing.Suspended(Optional.of(UNTIL));
        }
        return new Standing.Gone();
    });

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void passesALiveAccountOn() throws Exception {
        authenticateAs(ACTIVE.toString());
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/schedules"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void refusesAWithdrawnAccountWith401() throws Exception {
        authenticateAs(WITHDRAWN.toString());
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("POST", "/v1/categories"), response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("\"status\":401");
        assertThat(chain.getRequest()).as("다음 필터로 넘어가지 않는다").isNull();
    }

    @Test
    void refusesASubjectThatIsNotAUserId() throws Exception {
        authenticateAs("not-a-uuid");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/me"), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(401);
    }

    /** 인증 없는 요청은 보안 체인이 이미 가른다. 여기서는 손대지 않는다(공개 API가 지나간다). */
    @Test
    void leavesUnauthenticatedRequestsAlone() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/holidays"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    /** 관리 콘솔의 토큰은 관리자의 것이다. 사용자 계정으로 보지 않는다. */
    @Test
    void leavesTheAdminConsoleAlone() throws Exception {
        authenticateAs(WITHDRAWN.toString());
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(new MockHttpServletRequest("GET", "/admin/v1/users"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    /** 정지는 401이 아니라 403이다 — 앱이 재발급을 되풀이하지 않고 왜 막혔는지와 풀리는 때를 보여 준다. */
    @Test
    void refusesASuspendedAccountWith403AndWhenItEnds() throws Exception {
        authenticateAs(SUSPENDED.toString());
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/v1/teams"), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString())
                .contains("\"code\":\"ACCOUNT_SUSPENDED\"")
                .contains("\"suspendedUntil\":\"2026-10-15T00:00:00Z\"");
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void anIndefiniteSuspensionCarriesANullEnd() throws Exception {
        ActiveAccountFilter indefinite = new ActiveAccountFilter(userId -> new Standing.Suspended(Optional.empty()));
        authenticateAs(SUSPENDED.toString());
        MockHttpServletResponse response = new MockHttpServletResponse();

        indefinite.doFilter(new MockHttpServletRequest("POST", "/v1/reports"), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"suspendedUntil\":null");
    }

    /** 계정을 지우고, 로그아웃하고, 운영자에게 문의하고, 내 신고를 읽는 길은 정지 중에도 열려 있다. */
    @Test
    void letsASuspendedAccountWithdrawLogOutAndContactUs() throws Exception {
        authenticateAs(SUSPENDED.toString());
        for (MockHttpServletRequest open : List.of(
                new MockHttpServletRequest("DELETE", "/v1/me"),
                new MockHttpServletRequest("DELETE", "/v1/me/device-tokens"),
                new MockHttpServletRequest("POST", "/v1/inquiries"),
                new MockHttpServletRequest("GET", "/v1/reports"),
                new MockHttpServletRequest("GET", "/v1/reports/unread-count"))) {
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(open, new MockHttpServletResponse(), chain);

            assertThat(chain.getRequest())
                    .as(open.getMethod() + " " + open.getRequestURI())
                    .isNotNull();
        }
    }

    private static void authenticateAs(String subject) {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject(subject)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }
}
