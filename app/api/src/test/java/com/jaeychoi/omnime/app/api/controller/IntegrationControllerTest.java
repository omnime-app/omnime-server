package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.jaeychoi.omnime.domain.integration.AuthorizationRequest;
import com.jaeychoi.omnime.domain.integration.AuthorizationRequestStore;
import com.jaeychoi.omnime.domain.integration.CompleteIntegrationAuthorization;
import com.jaeychoi.omnime.domain.integration.DisconnectIntegration;
import com.jaeychoi.omnime.domain.integration.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.IntegrationConnectionRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.IntegrationOAuthGateway;
import com.jaeychoi.omnime.domain.integration.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.integration.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.IntegrationTokens;
import com.jaeychoi.omnime.domain.integration.ListIntegrationConnections;
import com.jaeychoi.omnime.domain.integration.ListIntegrationProviders;
import com.jaeychoi.omnime.domain.integration.RefreshIntegrationConnection;
import com.jaeychoi.omnime.domain.integration.StartIntegrationAuthorization;

/**
 * 연동 API의 HTTP 계약. 특히 <b>토큰이 응답에 실리지 않는지</b>와, 실패가 어떤 상태 코드로 나뉘는지를
 * 고정한다 — 클라이언트는 "다시 연결하세요"와 "잠시 후 다시"를 이 코드로 구분한다.
 */
class IntegrationControllerTest {

    private static final Instant NOW = Instant.parse("2026-08-29T00:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final FakeProviders providers = new FakeProviders();
    private final FakeAuthorizationRequests requests = new FakeAuthorizationRequests();
    private final FakeConnections connections = new FakeConnections();
    private final FakeOAuth oauth = new FakeOAuth();

    private static final String APP_RETURN_URI = "omnime://integration-callback";

    private final IntegrationController controller = new IntegrationController(
            new ListIntegrationProviders(providers),
            new StartIntegrationAuthorization(
                    providers, requests, () -> "state-1", oauth, Duration.ofMinutes(10), CLOCK),
            new CompleteIntegrationAuthorization(
                    providers,
                    requests,
                    oauth,
                    (providerKey, idToken) -> new IntegrationIdentity("webex-user-1", "a@example.com"),
                    connections,
                    CLOCK),
            new ListIntegrationConnections(connections, CLOCK),
            new RefreshIntegrationConnection(connections, oauth, Duration.ofMinutes(5), CLOCK),
            new DisconnectIntegration(connections, oauth));

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @BeforeEach
    void appReturnUri() {
        ReflectionTestUtils.setField(controller, "appReturnUri", APP_RETURN_URI);
    }

    @Test
    void listsTheCatalogWithAvailabilityAndOrder() throws Exception {
        mockMvc.perform(get("/v1/integrations/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("webex"))
                .andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[0].sortOrder").value(0))
                .andExpect(jsonPath("$[1].key").value("slack"))
                .andExpect(jsonPath("$[1].available").value(false));
    }

    @Test
    void startingAuthorizationReturnsTheUrlAndStateOnly() throws Exception {
        mockMvc.perform(post("/v1/integrations/webex/authorization"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("state-1"))
                .andExpect(jsonPath("$.authorizeUrl").value(Matchers.containsString("state=state-1")));
    }

    @Test
    void startingAuthorizationForAProviderThatIsNotReadyIsAConflict() throws Exception {
        mockMvc.perform(post("/v1/integrations/slack/authorization"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value(Matchers.containsString("not available yet")));
    }

    @Test
    void startingAuthorizationForAnUnknownProviderIsNotFound() throws Exception {
        mockMvc.perform(post("/v1/integrations/telegram/authorization")).andExpect(status().isNotFound());
    }

    /** 실패해도 앱으로 돌려보낸다. 브라우저에 에러를 남기면 사용자가 빠져나올 방법이 없다. */
    @Test
    void aCallbackWithAnUnknownStateStillReturnsToTheApp() throws Exception {
        mockMvc.perform(callback("code-1", "never-issued"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", APP_RETURN_URI + "?status=failed"));
    }

    @Test
    void aDeniedCallbackTellsTheAppTheUserRefused() throws Exception {
        mockMvc.perform(get("/v1/integrations/webex/callback").param("error", "access_denied"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", APP_RETURN_URI + "?status=denied"));
    }

    /** 인증 코드는 서버에만 머문다. 앱으로 돌아가는 것은 결과 한 마디뿐이다. */
    @Test
    void aSuccessfulCallbackReturnsOnlyTheStatus() throws Exception {
        mockMvc.perform(post("/v1/integrations/webex/authorization")).andExpect(status().isOk());

        mockMvc.perform(callback("code-1", "state-1"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", APP_RETURN_URI + "?status=connected"));
        assertThat(connections.saved).hasSize(1);
    }

    @Test
    void aRejectedRefreshTokenAsksTheUserToReconnect() throws Exception {
        UUID connectionId = connect().id();
        oauth.refreshFailure = new IntegrationRefreshRejectedException("invalid_grant");

        mockMvc.perform(post("/v1/integrations/" + connectionId + "/refresh"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(Matchers.containsString("needs to be reconnected")));

        mockMvc.perform(get("/v1/integrations"))
                .andExpect(jsonPath("$[0].status").value("NEEDS_RECONSENT"));
    }

    @Test
    void disconnectingRemovesTheConnection() throws Exception {
        UUID connectionId = connect().id();

        mockMvc.perform(delete("/v1/integrations/" + connectionId)).andExpect(status().isNoContent());

        mockMvc.perform(get("/v1/integrations")).andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(delete("/v1/integrations/" + connectionId)).andExpect(status().isNotFound());
    }

    private IntegrationConnection connect() {
        return connections.save(IntegrationConnection.connect(
                USER_ID,
                "webex",
                new IntegrationIdentity("webex-user-1", "a@example.com"),
                new IntegrationTokens("access-1", "refresh-1", Duration.ZERO, Duration.ofDays(90)),
                NOW));
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder callback(
            String code, String state) {
        return get("/v1/integrations/webex/callback").param("code", code).param("state", state);
    }

    private record FixedAccessToken(UUID userId) implements HandlerMethodArgumentResolver {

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
                    .issuedAt(NOW)
                    .expiresAt(NOW.plus(Duration.ofMinutes(30)))
                    .build();
        }
    }

    private static final class FakeProviders implements IntegrationProviderRepository {

        private final Map<String, IntegrationProvider> byKey = new LinkedHashMap<>();

        private FakeProviders() {
            byKey.put("webex", new IntegrationProvider("webex", "Webex", null, true, 0));
            byKey.put("slack", new IntegrationProvider("slack", "Slack", null, false, 1));
        }

        @Override
        public List<IntegrationProvider> findAll() {
            return List.copyOf(byKey.values());
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }

    private static final class FakeAuthorizationRequests implements AuthorizationRequestStore {

        private final Map<String, AuthorizationRequest> saved = new LinkedHashMap<>();

        @Override
        public void save(AuthorizationRequest request) {
            saved.put(request.state(), request);
        }

        @Override
        public Optional<AuthorizationRequest> consume(String state) {
            return Optional.ofNullable(saved.remove(state));
        }
    }

    private static final class FakeConnections implements IntegrationConnectionRepository {

        private final Map<UUID, IntegrationConnection> saved = new LinkedHashMap<>();

        @Override
        public List<IntegrationConnection> findAllByUserId(UUID userId) {
            return new ArrayList<>(saved.values());
        }

        @Override
        public Optional<IntegrationConnection> findByIdAndUserId(UUID id, UUID userId) {
            return Optional.ofNullable(saved.get(id));
        }

        @Override
        public Optional<IntegrationConnection> findByUserIdAndProviderKey(UUID userId, String providerKey) {
            return saved.values().stream()
                    .filter(connection -> connection.providerKey().equals(providerKey))
                    .findFirst();
        }

        @Override
        public IntegrationConnection save(IntegrationConnection connection) {
            saved.put(connection.id(), connection);
            return connection;
        }

        @Override
        public void deleteById(UUID id) {
            saved.remove(id);
        }
    }

    private static final class FakeOAuth implements IntegrationOAuthGateway {

        private RuntimeException refreshFailure;

        @Override
        public URI authorizeUrl(String providerKey, String state) {
            return URI.create("https://example.com/authorize?state=" + state);
        }

        @Override
        public IntegrationTokens exchangeCode(String providerKey, String code) {
            return new IntegrationTokens("access-1", "refresh-1", Duration.ofDays(14), Duration.ofDays(90));
        }

        @Override
        public IntegrationTokens refresh(String providerKey, String refreshToken) {
            if (refreshFailure != null) {
                throw refreshFailure;
            }
            return new IntegrationTokens("access-2", "refresh-2", Duration.ofDays(14), Duration.ofDays(90));
        }

        @Override
        public void revoke(String providerKey, String accessToken) {}
    }
}
