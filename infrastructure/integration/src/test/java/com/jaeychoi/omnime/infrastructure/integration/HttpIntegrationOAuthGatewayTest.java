package com.jaeychoi.omnime.infrastructure.integration;

import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.BAND_AUTHORIZE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.BAND_TOKEN_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.DISCORD_AUTHORIZE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.DISCORD_REVOKE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.DISCORD_TOKEN_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.SLACK_AUTHORIZE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.SLACK_REVOKE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.SLACK_TOKEN_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_AUTHORIZE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_REVOKE_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_TOKEN_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationInstallation;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationRefreshRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokens;

/**
 * 토큰 엔드포인트와의 계약. 무엇을 보내는지, 응답의 어떤 값으로 만료를 계산하는지, 그리고 어떤 실패를
 * "이 리프레시 토큰은 끝났다"로 읽는지를 고정한다.
 *
 * <p>제공자들을 나란히 둔 이유는 차이가 설정으로만 표현되는지 보기 위해서다 — 스코프 파라미터와
 * 구분자, response_type 전송 여부, 실패를 상태 코드로 말하는지 {@code ok=false}로 말하는지, 만료 없는
 * 토큰, 그리고 폐기 요청이 토큰을 헤더로 보내는지 본문으로 보내는지.
 */
class HttpIntegrationOAuthGatewayTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpIntegrationOAuthGateway gateway =
            new HttpIntegrationOAuthGateway(builder.build(), IntegrationPropertiesFixture.allProviders());

    /**
     * Webex 문서가 규정하는 파라미터는 다섯 개뿐이고, 모두 URL 인코딩되어야 한다. {@code :}와 {@code /}를
     * 날것으로 두면 문서 요구를 어긴다.
     */
    @Test
    void buildsAnAuthorizeUrlWithTheDocumentedParametersOnly() {
        URI url = gateway.authorizeUrl("webex", "state-1");

        assertThat(url.toString())
                .startsWith(WEBEX_AUTHORIZE_URL + "?")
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

    /**
     * Slack authorize 문서에는 {@code response_type}이 없고, 스코프는 봇을 뜻하는 {@code scope}가 아니라
     * {@code user_scope}에 쉼표로 구분해 넣는다. {@code scope}로 보내면 거절당하지 않은 채 봇 토큰이
     * 발급되고, 봇은 채널에 초대되기 전에는 아무것도 읽지 못한다.
     */
    @Test
    void putsSlackScopesInUserScopeSeparatedByCommasAndSendsNoResponseType() {
        URI url = gateway.authorizeUrl("slack", "state-2");

        assertThat(url.toString())
                .startsWith(SLACK_AUTHORIZE_URL + "?")
                .contains("client_id=slack-client-1")
                .contains("user_scope=channels%3Aread%2Cchannels%3Ahistory")
                .contains("state=state-2")
                .contains("redirect_uri=https%3A%2F%2Fapi.example.com%2Fv1%2Fintegrations%2Fslack%2Fcallback");
        assertThat(url.toString()).as("문서에 없는 파라미터는 보내지 않는다").doesNotContain("response_type");
        assertThat(url.toString()).as("봇 스코프 파라미터를 함께 보내지 않는다").doesNotContain("&scope=");
        // PKCE를 켜면 앱이 public client로 표시되고 Slack 지원팀 없이는 되돌릴 수 없다.
        assertThat(url.toString()).doesNotContain("code_challenge");
    }

    /**
     * Discord authorize 문서는 authorization code 흐름에 {@code response_type=code}를 규정하고, 스코프는
     * {@code scope}에 "url encoded spaces (%20)"로 구분해 넣는다고 못박는다. 둘 다 기본 방언 그대로라
     * 이 테스트가 확인하는 것은 기본값이 Discord에 맞는다는 사실이다.
     *
     * <p>{@code bot}이 함께 실린다. 이 스코프가 같은 동의 화면에 서버 선택기를 띄우고, {@code bot} 밖의
     * 스코프를 함께 요청했으므로 문서대로 authorization code grant가 이어져 토큰까지 한 번에 받는다.
     * {@code permissions}는 그 봇에게 줄 권한이라 봇을 넣는 흐름에서만 뜻이 있다.
     */
    @Test
    void putsDiscordScopesInScopeSeparatedByEncodedSpacesAndAsksForTheBotPermissions() {
        URI url = gateway.authorizeUrl("discord", "state-3");

        assertThat(url.toString())
                .startsWith(DISCORD_AUTHORIZE_URL + "?")
                .contains("response_type=code")
                .contains("client_id=discord-client-1")
                .contains("scope=identify%20guilds%20bot")
                .contains("state=state-3")
                .contains("permissions=66560")
                .contains("redirect_uri=https%3A%2F%2Fapi.example.com%2Fv1%2Fintegrations%2Fdiscord%2Fcallback");
        assertThat(url.toString()).as("이메일을 얻으려고 동의 화면을 넓히지 않는다").doesNotContain("email");
        // 문서가 bot 스코프에 기본 포함이라고 말한다. 적으면 동의 화면만 넓어진다.
        assertThat(url.toString()).as("bot에 기본 포함되는 스코프를 따로 적지 않는다").doesNotContain("applications.commands");
        // 어느 서버에 넣을지 우리는 모른다. 둘 다 그것을 안다는 전제의 파라미터다.
        assertThat(url.toString()).doesNotContain("guild_id").doesNotContain("disable_guild_select");
    }

    /**
     * 밴드 authorize 문서의 파라미터는 {@code response_type=code}, {@code client_id}, {@code redirect_uri} 셋이다.
     * 스코프는 개발자 센터에서 정하므로 보내지 않는다. {@code state}는 문서에 없지만 보낸다 — 콜백이 어느
     * 사용자의 연결인지 가를 다른 수단이 없다({@code HttpIntegrationOAuthGateway.authorizeUrl} 참고).
     */
    @Test
    void buildsTheBandAuthorizeUrlWithoutScopes() {
        URI url = gateway.authorizeUrl("naver-band", "state-6");

        assertThat(url.toString())
                .startsWith(BAND_AUTHORIZE_URL + "?")
                .contains("response_type=code")
                .contains("client_id=band-client-1")
                .contains("redirect_uri=https%3A%2F%2Fapi.example.com%2Fv1%2Fintegrations%2Fnaver-band%2Fcallback")
                .contains("state=state-6");
        assertThat(url.toString()).as("스코프는 콘솔에서 정한다").doesNotContain("scope");
    }

    /**
     * 밴드 토큰 발급은 {@code GET}이고 client id·secret은 {@code Authorization: Basic}으로 간다. 쿼리에는
     * 문서의 두 값({@code grant_type}, {@code code})만 싣는다 — 비밀값이 주소에 실리면 접근 로그에 남는다.
     */
    @Test
    void exchangesABandCodeWithGetAndBasicCredentials() {
        String basic =
                Base64.getEncoder().encodeToString("band-client-1:band-secret-1".getBytes(StandardCharsets.UTF_8));
        server.expect(requestTo(BAND_TOKEN_URL + "?grant_type=authorization_code&code=code-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + basic))
                .andRespond(withSuccess(
                        """
                        {
                          "access_token": "band-access-1",
                          "token_type": "bearer",
                          "refresh_token": "band-refresh-1",
                          "expires_in": 315359999,
                          "scope": "READ_PHOTO READ_ALBUM READ_POST READ_BAND_AND_USERS_LIST",
                          "user_key": "band-user-1"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("naver-band", "code-1");

        server.verify();
        assertThat(tokens.accessToken()).isEqualTo("band-access-1");
        assertThat(tokens.refreshToken()).isEqualTo("band-refresh-1");
        assertThat(tokens.expiresIn()).isEqualTo(Duration.ofSeconds(315359999));
    }

    /** 리프레시도 같은 모양이다. 쿼리에는 grant_type과 refresh_token만 간다. */
    @Test
    void refreshesABandTokenWithGetAndBasicCredentials() {
        server.expect(requestTo(BAND_TOKEN_URL + "?grant_type=refresh_token&refresh_token=band-refresh-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, Matchers.startsWith("Basic ")))
                .andRespond(withSuccess(
                        "{\"access_token\":\"band-access-2\",\"expires_in\":315359999}", MediaType.APPLICATION_JSON));

        assertThat(gateway.refresh("naver-band", "band-refresh-1").accessToken())
                .isEqualTo("band-access-2");
        server.verify();
    }

    /** GET 토큰 요청이 연결에서 실패하면 원래 예외를 달지 않는다 — 그 메시지에는 요청 주소 전체가 실린다. */
    @Test
    void dropsTheRequestAddressWhenTheBandTokenEndpointCannotBeReached() {
        server.expect(requestTo(BAND_TOKEN_URL + "?grant_type=authorization_code&code=code-1"))
                .andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> gateway.exchangeCode("naver-band", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class)
                .hasNoCause()
                .hasMessageNotContaining("code=code-1");
    }

    /** 밴드를 위해 더한 GET·Basic 경로는 기존 제공자에게 닿지 않는다. 여전히 POST form에 자격 증명을 싣는다. */
    @Test
    void keepsPostFormCredentialsForProvidersThatDeclareNoTokenDialect() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andExpect(content().string(Matchers.containsString("client_id=client-1")))
                .andExpect(content().string(Matchers.containsString("client_secret=secret-1")))
                .andExpect(content().string(Matchers.containsString("redirect_uri=")))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-1\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        gateway.exchangeCode("webex", "code-1");

        server.verify();
    }

    /** 추가 파라미터를 적지 않은 제공자에게는 아무것도 더 붙지 않는다. 기존 두 제공자가 그렇다. */
    @Test
    void sendsNoExtraAuthorizeParametersForProvidersThatDeclareNone() {
        assertThat(gateway.authorizeUrl("webex", "state-4").toString()).doesNotContain("permissions");
        assertThat(gateway.authorizeUrl("slack", "state-5").toString()).doesNotContain("permissions");
    }

    /** 토큰 교환은 form 본문에 client id·secret을 함께 싣는다. Discord 문서가 허용하는 두 방식 중 하나다. */
    @Test
    void exchangesADiscordCodeWithTheCredentialsInTheFormBody() {
        server.expect(requestTo(DISCORD_TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(Matchers.containsString("client_id=discord-client-1")))
                .andExpect(content().string(Matchers.containsString("client_secret=discord-secret-1")))
                .andExpect(content().string(Matchers.containsString("grant_type=authorization_code")))
                .andRespond(withSuccess(
                        """
                        {
                          "access_token": "discord-access-1",
                          "token_type": "Bearer",
                          "expires_in": 604800,
                          "refresh_token": "discord-refresh-1",
                          "scope": "identify guilds"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("discord", "code-1");

        server.verify();
        assertThat(tokens.accessToken()).isEqualTo("discord-access-1");
        assertThat(tokens.refreshToken()).isEqualTo("discord-refresh-1");
        assertThat(tokens.expiresIn()).isEqualTo(Duration.ofDays(7));
    }

    /**
     * 봇을 어느 서버에 넣었는지는 토큰 응답만 알려 준다. {@code /users/@me/guilds}는 사용자가 속한 길드
     * 전부를 줄 뿐 방금 무엇을 골랐는지는 말하지 않는다. 이 값을 놓치면 연동이 계정 단위로 묶여, 서버를
     * 둘 붙여도 행이 하나가 되고 어느 서버가 붙어 있는지 화면에서 알 수 없다.
     *
     * <p>본문은 문서의 예시 형태 그대로다. Guild 객체는 훨씬 크지만 우리가 읽는 것은 id와 이름뿐이다.
     */
    @Test
    void readsTheInstalledGuildFromTheDiscordTokenResponse() {
        server.expect(requestTo(DISCORD_TOKEN_URL))
                .andRespond(withSuccess(
                        """
                        {
                          "token_type": "Bearer",
                          "guild": {
                            "mfa_level": 0,
                            "emojis": [],
                            "application_id": null,
                            "name": "SomeTest",
                            "afk_timeout": 300,
                            "id": "2909267986347357250",
                            "icon": null
                          },
                          "access_token": "discord-access-1",
                          "scope": "identify guilds bot",
                          "expires_in": 604800,
                          "refresh_token": "discord-refresh-1"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("discord", "code-1");

        server.verify();
        assertThat(tokens.installation()).isEqualTo(new IntegrationInstallation("2909267986347357250", "SomeTest"));
    }

    /**
     * 설치 대상이라는 개념이 없는 제공자에게는 비어 있다. Slack의 {@code team}을 여기로 끌어오지 않는다 —
     * 워크스페이스는 계정 응답의 {@code team_id}가 이미 알려 주고, 사용자 토큰이 볼 수 있는 대화는
     * 워크스페이스가 아니라 사람마다 다르므로 계정 식별자에서 사용자를 떼면 안 된다.
     */
    @Test
    void leavesTheInstallationEmptyForProvidersThatNameNone() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "access_token": "xoxb-bot-1",
                          "team": { "id": "T024BE7LD", "name": "Omnime" },
                          "authed_user": { "access_token": "xoxp-user-1", "token_type": "user" }
                        }
                        """,
                        MediaType.APPLICATION_JSON));
        assertThat(gateway.exchangeCode("slack", "code-1").installation()).isNull();

        server.reset();
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-1\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));
        assertThat(gateway.exchangeCode("webex", "code-1").installation()).isNull();
    }

    /** PKCE를 끈 제공자에게는 토큰 교환에서도 검증자를 보내지 않는다. */
    @Test
    void omitsTheCodeVerifierWhenTheProviderDoesNotSupportPkce() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andExpect(content().string(Matchers.not(Matchers.containsString("code_verifier"))))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-1\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        gateway.exchangeCode("webex", "code-1");

        server.verify();
    }

    /** 만료는 응답값으로만 계산한다. 문서에 적힌 14일/90일을 코드에 박지 않는다. */
    @Test
    void takesBothExpiriesFromTheTokenResponse() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(Matchers.containsString("client_secret=secret-1")))
                .andExpect(content().string(Matchers.containsString("grant_type=authorization_code")))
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
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andRespond(withSuccess(
                        "{\"access_token\":\"access-2\",\"expires_in\":1209600}", MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.refresh("webex", "refresh-1");

        assertThat(tokens.refreshTokenExpiresIn()).isNull();
        assertThat(tokens.hasRefreshToken()).isFalse();
    }

    /**
     * Slack은 사용자 토큰을 {@code authed_user}에 중첩해 넣고 최상위에는 봇 토큰을 담는다. 최상위만 읽으면
     * 사용자 대화를 읽을 수 없는 봇 토큰을 저장하게 된다.
     */
    @Test
    void takesTheSlackUserTokenFromAuthedUserRatherThanTheBotToken() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "access_token": "xoxb-bot-1",
                          "token_type": "bot",
                          "app_id": "A0118NQPZZC",
                          "team": { "id": "T024BE7LD", "name": "Omnime" },
                          "authed_user": {
                            "id": "U065VRX1T0",
                            "scope": "channels:history",
                            "access_token": "xoxp-user-1",
                            "token_type": "user"
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("slack", "code-1");

        server.verify();
        assertThat(tokens.accessToken()).isEqualTo("xoxp-user-1");
    }

    /**
     * Slack은 token rotation을 켜지 않는 한 {@code expires_in}을 주지 않는다. 없음은 오류가 아니라 만료가
     * 없다는 뜻이므로, 응답을 거절하지도 수명을 지어내지도 않는다.
     */
    @Test
    void readsAMissingExpiresInAsNoExpiryInsteadOfRejectingTheResponse() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "authed_user": { "access_token": "xoxp-user-1", "token_type": "user" }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("slack", "code-1");

        assertThat(tokens.accessToken()).isEqualTo("xoxp-user-1");
        assertThat(tokens.expiresIn()).isNull();
        assertThat(tokens.accessTokenExpiresAt(java.time.Instant.now())).isNull();
    }

    /** rotation을 켜면 수명과 리프레시 토큰이 사용자 토큰과 같은 자리에 온다. 셋을 함께 가져와야 한다. */
    @Test
    void takesTheUserTokenLifetimeAndRefreshTokenFromTheSameNestedObject() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "access_token": "xoxe.xoxb-1",
                          "expires_in": 43200,
                          "refresh_token": "xoxe-1-bot",
                          "authed_user": {
                            "access_token": "xoxe.xoxp-1",
                            "expires_in": 43200,
                            "refresh_token": "xoxe-1-user",
                            "token_type": "user"
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationTokens tokens = gateway.exchangeCode("slack", "code-1");

        assertThat(tokens.accessToken()).isEqualTo("xoxe.xoxp-1");
        assertThat(tokens.refreshToken()).isEqualTo("xoxe-1-user");
        assertThat(tokens.expiresIn()).isEqualTo(Duration.ofHours(12));
    }

    /** Slack은 실패도 HTTP 200으로 답한다. 상태 코드만 보면 실패가 성공으로 읽힌다. */
    @Test
    void readsAnOkFalseBodyAsAFailureEvenThoughTheStatusIs200() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(withSuccess("{\"ok\":false,\"error\":\"invalid_code\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.exchangeCode("slack", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class)
                .hasMessageContaining("invalid_code");
    }

    /** Slack이 죽은 리프레시 토큰에 쓰는 코드는 invalid_grant가 아니라 invalid_refresh_token이다. */
    @Test
    void readsInvalidRefreshTokenOnRefreshAsADeadRefreshToken() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(
                        withSuccess("{\"ok\":false,\"error\":\"invalid_refresh_token\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.refresh("slack", "xoxe-1-user"))
                .isInstanceOf(IntegrationRefreshRejectedException.class);
    }

    /** 교환 단계의 ok=false는 리프레시 토큰과 무관하다. 재동의로 읽지 않는다. */
    @Test
    void neverReadsAnOkFalseExchangeFailureAsADeadRefreshToken() {
        server.expect(requestTo(SLACK_TOKEN_URL))
                .andRespond(
                        withSuccess("{\"ok\":false,\"error\":\"invalid_refresh_token\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.exchangeCode("slack", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    @Test
    void readsInvalidGrantOnRefreshAsADeadRefreshToken() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\",\"error_description\":\"expired\"}"));

        assertThatThrownBy(() -> gateway.refresh("webex", "refresh-1"))
                .isInstanceOf(IntegrationRefreshRejectedException.class);
    }

    /** 5xx는 제공자 사정이다. 연동을 재동의로 내릴 근거가 아니다. */
    @Test
    void readsAServerErrorAsATransientFailure() {
        server.expect(requestTo(WEBEX_TOKEN_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.refresh("webex", "refresh-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    /** 교환 단계의 4xx는 리프레시 토큰과 무관하다. invalid_grant 여도 재동의로 읽지 않는다. */
    @Test
    void neverReadsAnExchangeFailureAsADeadRefreshToken() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":\"invalid_grant\"}"));

        assertThatThrownBy(() -> gateway.exchangeCode("webex", "code-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    @Test
    void refusesAResponseWithoutAnAccessToken() {
        server.expect(requestTo(WEBEX_TOKEN_URL))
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
        HttpIntegrationOAuthGateway revoking = new HttpIntegrationOAuthGateway(
                builder.build(),
                IntegrationPropertiesFixture.properties(
                        "webex", IntegrationPropertiesFixture.webexRevocableAt(URI.create(WEBEX_REVOKE_URL))));

        server.expect(requestTo(WEBEX_REVOKE_URL + "?clientId=client-1"))
                .andExpect(method(HttpMethod.DELETE))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        revoking.revoke("webex", "access-1");

        server.verify();
    }

    /** Slack의 auth.revoke는 GET이고 clientId를 받지 않는다. 토큰만 Authorization 헤더로 간다. */
    @Test
    void revokesASlackTokenWithAGetAndNoClientId() {
        server.expect(requestTo(SLACK_REVOKE_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer xoxp-user-1"))
                .andRespond(withSuccess("{\"ok\":true,\"revoked\":true}", MediaType.APPLICATION_JSON));

        gateway.revoke("slack", "xoxp-user-1");

        server.verify();
    }

    /**
     * Discord는 RFC 7009다. 폐기할 토큰을 Authorization 헤더가 아니라 본문 {@code token}에 싣고 client
     * id·secret도 같은 본문에 함께 간다. 헤더로 보내면 무엇을 지울지 말하지 않은 요청이 되어 아무것도
     * 지워지지 않는다.
     */
    @Test
    void revokesADiscordTokenWithAPostThatCarriesTheTokenInTheFormBody() {
        server.expect(requestTo(DISCORD_REVOKE_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andExpect(content().string(Matchers.containsString("token=discord-access-1")))
                .andExpect(content().string(Matchers.containsString("client_id=discord-client-1")))
                .andExpect(content().string(Matchers.containsString("client_secret=discord-secret-1")))
                .andRespond(withStatus(HttpStatus.OK));

        gateway.revoke("discord", "discord-access-1");

        server.verify();
    }

    /** 제공자가 폐기에 실패해도 예외를 올리지 않는다. 끊겠다는 요청이 여기서 막히면 안 된다. */
    @Test
    void swallowsARevocationFailure() {
        server.expect(requestTo(SLACK_REVOKE_URL)).andRespond(withServerError());

        gateway.revoke("slack", "xoxp-user-1");

        server.verify();
    }
}
