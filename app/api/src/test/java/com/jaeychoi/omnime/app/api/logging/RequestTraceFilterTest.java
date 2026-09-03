package com.jaeychoi.omnime.app.api.logging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class RequestTraceFilterTest {

    private static final AccessLogProperties ENABLED = new AccessLogProperties(true, List.of("/actuator/**"));

    private ListAppender<ILoggingEvent> recorded;
    private Logger filterLogger;

    @BeforeEach
    void attachRecorder() {
        recorded = new ListAppender<>();
        recorded.start();
        filterLogger = (Logger) LoggerFactory.getLogger(RequestTraceFilter.class);
        filterLogger.addAppender(recorded);
    }

    @AfterEach
    void detachRecorder() {
        filterLogger.detachAppender(recorded);
        MDC.clear();
    }

    @Test
    void assignsARequestIdAndHandsItBackInTheResponseHeader() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTraceFilter(ENABLED).doFilter(get("/v1/schedules"), response, new MockFilterChain());

        assertThat(response.getHeader(RequestTraceFilter.REQUEST_ID_HEADER)).isNotBlank();
    }

    @Test
    void putsTheRequestIdOnTheMdcForTheWholeRequestAndClearsItAfterwards() throws Exception {
        AtomicReference<String> seenInsideTheChain = new AtomicReference<>();

        new RequestTraceFilter(ENABLED)
                .doFilter(get("/v1/schedules"), new MockHttpServletResponse(), capture(seenInsideTheChain));

        assertThat(seenInsideTheChain.get()).isNotBlank();
        assertThat(MDC.get(RequestTraceFilter.REQUEST_ID_KEY)).isNull();
    }

    @Test
    void reusesAnInboundRequestIdSoOneCallStaysOneIdAcrossProxies() throws Exception {
        MockHttpServletRequest request = get("/v1/schedules");
        request.addHeader(RequestTraceFilter.REQUEST_ID_HEADER, "edge-7f3a91");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTraceFilter(ENABLED).doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(RequestTraceFilter.REQUEST_ID_HEADER)).isEqualTo("edge-7f3a91");
    }

    @Test
    void refusesAnInboundRequestIdThatCouldForgeALogLine() throws Exception {
        MockHttpServletRequest request = get("/v1/schedules");
        request.addHeader(RequestTraceFilter.REQUEST_ID_HEADER, "abc\nERROR everything is on fire");
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTraceFilter(ENABLED).doFilter(request, response, new MockFilterChain());

        assertThat(response.getHeader(RequestTraceFilter.REQUEST_ID_HEADER)).doesNotContain("\n");
    }

    @Test
    void logsMethodPathStatusAndUserButNeitherQueryStringNorHeaders() throws Exception {
        MockHttpServletRequest request = get("/v1/schedules");
        request.setQueryString("keyword=%EC%A0%80%EB%85%81%EC%95%BD%EC%86%8D");
        request.addHeader("Authorization", "Bearer a-real-access-token");

        new RequestTraceFilter(ENABLED).doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(recorded.list).hasSize(1);
        assertThat(recorded.list.getFirst().getLevel()).isEqualTo(Level.INFO);
        assertThat(recorded.list.getFirst().getFormattedMessage())
                .startsWith("GET /v1/schedules -> 200 in ")
                .endsWith("user=-")
                .doesNotContain("keyword")
                .doesNotContain("a-real-access-token");
    }

    @Test
    void reportsTheAuthenticatedUserThatTheInnerFilterHandedOver() throws Exception {
        MockHttpServletRequest request = get("/v1/schedules");
        request.setAttribute(AuthenticatedUserFilter.USER_ID_ATTRIBUTE, "0199a1c2-0000-7000-8000-000000000001");

        new RequestTraceFilter(ENABLED).doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(recorded.list.getFirst().getFormattedMessage())
                .endsWith("user=0199a1c2-0000-7000-8000-000000000001");
    }

    @Test
    void raisesAServerErrorToWarnSoItLandsInTheErrorFileWithoutPagingSlackTwice() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(503);

        new RequestTraceFilter(ENABLED).doFilter(get("/v1/schedules"), response, new MockFilterChain());

        assertThat(recorded.list.getFirst().getLevel()).isEqualTo(Level.WARN);
    }

    @Test
    void staysQuietOnTheHealthCheckThatArrivesEveryFewSeconds() throws Exception {
        new RequestTraceFilter(ENABLED)
                .doFilter(get("/actuator/health"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(recorded.list).isEmpty();
    }

    @Test
    void keepsTheRequestIdEvenWhenTheAccessLineIsSwitchedOff() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new RequestTraceFilter(new AccessLogProperties(false, List.of()))
                .doFilter(get("/v1/schedules"), response, new MockFilterChain());

        assertThat(recorded.list).isEmpty();
        assertThat(response.getHeader(RequestTraceFilter.REQUEST_ID_HEADER)).isNotBlank();
    }

    private static MockHttpServletRequest get(String path) {
        return new MockHttpServletRequest("GET", path);
    }

    private static MockFilterChain capture(AtomicReference<String> target) {
        return new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
                target.set(MDC.get(RequestTraceFilter.REQUEST_ID_KEY));
            }
        };
    }
}
