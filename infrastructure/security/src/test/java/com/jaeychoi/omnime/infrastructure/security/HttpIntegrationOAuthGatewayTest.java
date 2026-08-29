package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.IntegrationTokens;

/**
 * 토큰 엔드포인트와의 계약. 무엇을 보내는지(PKCE 검증자와 client secret)와, 응답의 어떤 값으로 만료를
 * 계산하는지, 그리고 어떤 실패를 "이 리프레시 토큰은 끝났다"로 읽는지를 고정한다.
 */
class HttpIntegrationOAuthGatewayTest {

    private static final String TOKEN_URL = "https://webexapis.com/v1/access_token";
    private static final String REVOKE_URL = "https://webexapis.com/v1/authorizations";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpIntegrationOAuthGateway gateway = new HttpIntegrationOAuthGateway(builder.build(), properties());

    /**
     * Webex 문서가 규정하는 파라미터는 다섯 개뿐이고, 모두 URL 인코딩되어야 한다. {@code :}와 {@code /}를
     * 날것으로 두면 문서 요구를 어긴다.
     */
    @Test
    void buildsAnAuthorizeUrlWithTheDocumentedParametersOnly() {
        URI url = gateway.authorizeUrl("webex", "state-1");

        assertThat(url.toString())
                .startsWith("https://webexapis.com/v1/authorize?")
                .contains("response_type=code")
                .contains("client_id=client-1")
                .contains("redirect_uri=omnime%3A%2F%2Fintegration-callback")
                .contains("state=state-1")
                .contains("scope=spark%3Apeople_read%20spark%3Amessages_read");
        assertThat(url.toString()).as("포괄 스코프를 요청하지 않는다").doesNotContain("spark:all");
        // OIDC 스코프는 Webex Integration 카탈로그에 없다. 요청하면 invalid_scope로 거절당한다.
        assertThat(url.toString()).as("OIDC 스코프를 요청하지 않는다").doesNotContain("openid");
        assertThat(url.toString()).as("PKCE를 지원하지 않는 제공자에게는 보내지 않는다").doesNotContain("code_challenge");
    }

    /** PKCE를 끈 제공자에게는 토큰 교환에서도 검증자를 보내지 않는다. */
    @Test
    void omitsTheCodeVerifierWhenTheProviderDoesNotSupportPkce() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content()
                        .string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("code_verifier"))))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-1\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        gateway.exchangeCode("webex", "code-1");

        server.verify();
    }

    /** 만료는 응답값으로만 계산한다. 문서에 적힌 14일/90일을 코드에 박지 않는다. */
    @Test
    void takesBothExpiriesFromTheTokenResponse() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("client_secret=secret-1")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=authorization_code")))
                .andRespond(withSuccess(
                        """
                        {
                          "access_token": "access-1",
                          "expires_in": 1209600,
                          "refresh_token": "refresh-1",
                          "refresh_token_expires_in": 7776000
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("webex", "code-1");

        server.verify();
        assertThat(tokens.accessToken()).isEqualTo("access-1");
        assertThat(tokens.expiresIn()).isEqualTo(Duration.ofDays(14));
        assertThat(tokens.refreshTokenExpiresIn()).isEqualTo(Duration.ofDays(90));
    }

    /** 제공자가 리프레시 토큰 수명을 주지 않으면 비워 둔다. 90일을 지어내면 멀쩡한 연동이 끊긴다. */
    @Test
    void leavesTheRefreshTokenLifetimeEmptyWhenTheResponseOmitsIt() {
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-2\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.refresh("webex", "refresh-1");

        assertThat(tokens.refreshTokenExpiresIn()).isNull();
        assertThat(tokens.hasRefreshToken()).isFalse();
    }

    @Test
    void readsInvalidGrantOnRefreshAsADeadRefreshToken() {
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\",\"error_description\":\"expired\"}"));

        assertThatThrownBy(() -> gateway.refresh("webex", "refresh-1"))
                .isInstanceOf(IntegrationRefreshRejectedException.class);
    }

    /** 5xx는 제공자 사정이다. 연동을 재동의로 내릴 근거가 아니다. */
    @Test
    void readsAServerErrorAsATransientFailure() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.refresh("webex", "refresh-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    /** 교환 단계의 4xx는 리프레시 토큰과 무관하다. invalid_grant 여도 재동의로 읽지 않는다. */
    @Test
    void neverReadsAnExchangeFailureAsADeadRefreshToken() {
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\"}"));

        assertThatThrownBy(() -> gateway.exchangeCode("webex", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    @Test
    void refusesAResponseWithoutAnAccessToken() {
        server.expect(requestTo(TOKEN_URL))
                .andRespond(withSuccess("{\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.exchangeCode("webex", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    /** 폐기 엔드포인트가 설정돼 있지 않으면 아무 데도 부르지 않는다. */
    @Test
    void skipsRevocationWhenTheProviderHasNoRevokeEndpoint() {
        gateway.revoke("webex", "access-1");

        server.verify();
    }

    /** 연동 해제는 제공자 쪽 인가까지 지운다. 우리 행만 지우면 사용자는 여전히 승인된 상태로 남는다. */
    @Test
    void deletesTheAuthorizationForOurClientWhenRevoking() {
        HttpIntegrationOAuthGateway revoking = new HttpIntegrationOAuthGateway(builder.build(), revocable());

        server.expect(requestTo(REVOKE_URL + "?clientId=client-1"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        revoking.revoke("webex", "access-1");

        server.verify();
    }

    /** 제공자가 폐기에 실패해도 예외를 올리지 않는다. 끊겠다는 요청이 여기서 막히면 안 된다. */
    @Test
    void swallowsARevocationFailure() {
        HttpIntegrationOAuthGateway revoking = new HttpIntegrationOAuthGateway(builder.build(), revocable());
        server.expect(requestTo(REVOKE_URL + "?clientId=client-1")).andRespond(withServerError());

        revoking.revoke("webex", "access-1");

        server.verify();
    }

    private static IntegrationProperties revocable() {
        IntegrationProperties.Provider base = properties().oauth().get("webex");
        return new IntegrationProperties(
                null,
                Duration.ofMinutes(10),
                Duration.ofMinutes(5),
                Map.of(
                        "webex",
                        new IntegrationProperties.Provider(
                                base.enabled(),
                                base.clientId(),
                                base.clientSecret(),
                                base.redirectUri(),
                                base.authorizeUrl(),
                                base.tokenUrl(),
                                URI.create(REVOKE_URL),
                                base.accountUrl(),
                                base.scopes())));
    }

    private static IntegrationProperties properties() {
        return new IntegrationProperties(
                null,
                Duration.ofMinutes(10),
                Duration.ofMinutes(5),
                Map.of(
                        "webex",
                        new IntegrationProperties.Provider(
                                true,
                                "client-1",
                                "secret-1",
                                URI.create("omnime://integration-callback"),
                                URI.create("https://webexapis.com/v1/authorize"),
                                URI.create(TOKEN_URL),
                                null,
                                URI.create("https://webexapis.com/v1/people/me"),
                                List.of("spark:people_read", "spark:messages_read"))));
    }
}
