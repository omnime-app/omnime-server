package com.jaeychoi.omnime.app.api.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class AuthenticatedUserFilterTest {

    private static final String USER_ID = "0199a1c2-0000-7000-8000-000000000001";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void handsTheAuthenticatedUserToTheOuterFilterThroughARequestAttribute() throws Exception {
        authenticateAs(USER_ID);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/schedules");

        new AuthenticatedUserFilter().doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(AuthenticatedUserFilter.userIdOf(request)).isEqualTo(USER_ID);
    }

    @Test
    void putsTheUserOnTheMdcDuringTheRequestAndTakesItOffAfterwards() throws Exception {
        authenticateAs(USER_ID);
        AtomicReference<String> seenInsideTheChain = new AtomicReference<>();

        new AuthenticatedUserFilter()
                .doFilter(
                        new MockHttpServletRequest("GET", "/v1/schedules"),
                        new MockHttpServletResponse(),
                        capture(seenInsideTheChain));

        assertThat(seenInsideTheChain.get()).isEqualTo(USER_ID);
        assertThat(MDC.get(RequestTraceFilter.USER_ID_KEY)).isNull();
    }

    @Test
    void reportsNoUserForAnAnonymousRequest() throws Exception {
        SecurityContextHolder.getContext()
                .setAuthentication(new AnonymousAuthenticationToken(
                        "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v1/auth/sign-in");

        new AuthenticatedUserFilter().doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(AuthenticatedUserFilter.userIdOf(request)).isEqualTo("-");
    }

    private static void authenticateAs(String userId) {
        TestingAuthenticationToken authentication = new TestingAuthenticationToken(userId, "token");
        authentication.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    private static MockFilterChain capture(AtomicReference<String> target) {
        return new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                target.set(MDC.get(RequestTraceFilter.USER_ID_KEY));
            }
        };
    }
}
