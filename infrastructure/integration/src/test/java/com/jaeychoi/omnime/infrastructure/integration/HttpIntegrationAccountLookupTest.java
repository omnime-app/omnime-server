package com.jaeychoi.omnime.infrastructure.integration;

import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.BAND_ACCOUNT_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.DISCORD_ACCOUNT_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.SLACK_ACCOUNT_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_ACCOUNT_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationTokenExchangeFailedException;

/**
 * 연동 계정 확인의 계약. id_token을 쓰지 않는 대신 액세스 토큰으로 제공자에게 직접 묻는다.
 *
 * <p>Webex는 {@code id}/{@code emails[]}를, OIDC userinfo를 쓰는 제공자는 {@code sub}/{@code email}을,
 * Slack {@code auth.test}는 {@code user_id}를, Discord {@code /users/@me}는 {@code id}와 표시 이름을
 * 준다. 모두 읽어야 제공자를 늘릴 때 어댑터를 새로 만들지 않는다.
 */
class HttpIntegrationAccountLookupTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpIntegrationAccountLookup lookup =
            new HttpIntegrationAccountLookup(builder.build(), IntegrationPropertiesFixture.allProviders());

    @Test
    void readsTheWebexShapedAccount() {
        server.expect(requestTo(WEBEX_ACCOUNT_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess(
                        "{\"id\":\"webex-user-1\",\"emails\":[\"a@example.com\"],\"displayName\":\"A\"}",
                        MediaType.APPLICATION_JSON));

        IntegrationIdentity identity = lookup.lookup("webex", "access-1");

        server.verify();
        assertThat(identity).isEqualTo(new IntegrationIdentity("webex-user-1", "a@example.com", null));
    }

    /**
     * Discord {@code /users/@me}는 {@code identify} 스코프만으로 {@code id}와 표시 이름을 준다. 이메일은
     * {@code email} 스코프를 따로 받아야 오고 우리는 받지 않으므로 비어 있는 것이 정상이다.
     *
     * <p>이 포트가 주는 것은 동의한 계정까지다. Discord 연동을 실제로 특정하는 것은 봇이 들어간 서버이고
     * 그 사실은 토큰 응답에만 실려 오므로, 둘을 합치는 일은 {@code CompleteIntegrationAuthorization}이
     * 한다. 여기서 고정하는 것은 그 합치기의 바탕이 되는 계정 신원이다.
     */
    @Test
    void readsTheDiscordShapedAccountAndLabelsItWithTheDisplayName() {
        server.expect(requestTo(DISCORD_ACCOUNT_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer discord-access-1"))
                .andRespond(withSuccess(
                        """
                        {
                          "id": "80351110224678912",
                          "username": "nelly",
                          "global_name": "Nelly",
                          "discriminator": "0",
                          "avatar": "8342729096ea3675442027381ff50dfe"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationIdentity identity = lookup.lookup("discord", "discord-access-1");

        server.verify();
        assertThat(identity).isEqualTo(new IntegrationIdentity("80351110224678912", null, "Nelly"));
    }

    /** {@code global_name}은 사용자가 표시 이름을 정하지 않으면 오지 않는다. 그때는 username으로 부른다. */
    @Test
    void fallsBackToTheDiscordUsernameWhenNoDisplayNameIsSet() {
        server.expect(requestTo(DISCORD_ACCOUNT_URL))
                .andRespond(withSuccess(
                        "{\"id\":\"80351110224678912\",\"username\":\"nelly\",\"global_name\":null}",
                        MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("discord", "discord-access-1"))
                .isEqualTo(new IntegrationIdentity("80351110224678912", null, "nelly"));
    }

    /**
     * 밴드 {@code GET /v2/profile}은 토큰을 헤더가 아니라 쿼리 {@code access_token}으로 받고, 답을
     * {@code result_data}로 감싼다. 계정을 가르는 것은 {@code user_key}다. 값은 퍼센트 인코딩해 싣는다.
     */
    @Test
    void readsTheBandProfileWithTheTokenInTheQuery() {
        server.expect(requestTo(BAND_ACCOUNT_URL + "?access_token=band%2Baccess%2F1%3D"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(
                        """
                        {
                          "result_code": 1,
                          "result_data": {
                            "user_key": "AABsyHx0b0aVt4sBalqS0-y2",
                            "profile_image_url": "http://band.phinf.campmobile.net/profile.jpg",
                            "name": "밴드사용자",
                            "is_app_member": true,
                            "message_allowed": true
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationIdentity identity = lookup.lookup("naver-band", "band+access/1=");

        server.verify();
        assertThat(identity).isEqualTo(new IntegrationIdentity("AABsyHx0b0aVt4sBalqS0-y2", null, "밴드사용자"));
    }

    /** 밴드는 실패도 HTTP 200에 {@code result_code}로 싣는다. 1이 아니면 실패다. */
    @Test
    void readsABandResultCodeOtherThanOneAsAFailure() {
        server.expect(requestTo(BAND_ACCOUNT_URL + "?access_token=band-access-1"))
                .andRespond(withSuccess("{\"result_code\":10401,\"result_data\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup("naver-band", "band-access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class)
                .hasMessageContaining("result_code 10401");
    }

    /** 연결 실패 메시지에는 요청 주소가, 곧 토큰이 실린다. 가린 메시지만 남기고 원래 예외는 달지 않는다. */
    @Test
    void hidesTheBandTokenWhenTheProfileEndpointCannotBeReached() {
        server.expect(requestTo(BAND_ACCOUNT_URL + "?access_token=band-access-1"))
                .andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> lookup.lookup("naver-band", "band-access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class)
                .hasNoCause()
                .hasMessageNotContaining("band-access-1");
    }

    @Test
    void readsTheOidcUserinfoShapedAccount() {
        server.expect(requestTo(WEBEX_ACCOUNT_URL))
                .andRespond(
                        withSuccess("{\"sub\":\"user-9\",\"email\":\"b@example.com\"}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1"))
                .isEqualTo(new IntegrationIdentity("user-9", "b@example.com", null));
    }

    /**
     * Slack {@code auth.test}는 Web API 메서드라 문서가 POST로 규정하고, 응답에 이메일이 없다. 계정을
     * 특정하는 것은 id이므로 그것만으로 연동이 성립해야 한다.
     */
    @Test
    void readsTheSlackShapedAccountOverPostWithoutAnEmail() {
        server.expect(requestTo(SLACK_ACCOUNT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer xoxp-user-1"))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "url": "https://omnime.slack.com/",
                          "team": "Omnime",
                          "user": "jaeychoi",
                          "team_id": "T024BE7LD",
                          "user_id": "U065VRX1T0"
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        IntegrationIdentity identity = lookup.lookup("slack", "xoxp-user-1");

        server.verify();
        assertThat(identity)
                .as("워크스페이스와 사용자를 함께 담아야 같은 사람의 다른 워크스페이스가 서로를 덮어쓰지 않는다")
                .isEqualTo(new IntegrationIdentity("T024BE7LD:U065VRX1T0", null, "Omnime"));
    }

    /** 스코프가 모자라거나 토큰이 죽으면 Slack은 200에 ok=false로 답한다. 성공으로 읽으면 안 된다. */
    @Test
    void readsAnOkFalseAccountResponseAsAFailure() {
        server.expect(requestTo(SLACK_ACCOUNT_URL))
                .andRespond(withSuccess("{\"ok\":false,\"error\":\"invalid_auth\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup("slack", "xoxp-user-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class)
                .hasMessageContaining("invalid_auth");
    }

    /** 이메일은 없을 수 있다. 계정을 특정하는 것은 id이므로 그것만 있으면 연동은 성립한다. */
    @Test
    void acceptsAnAccountWithoutAnEmail() {
        server.expect(requestTo(WEBEX_ACCOUNT_URL))
                .andRespond(withSuccess("{\"id\":\"webex-user-1\"}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1")).isEqualTo(new IntegrationIdentity("webex-user-1", null, null));
    }

    @Test
    void failsWhenTheResponseCarriesNoAccountId() {
        server.expect(requestTo(WEBEX_ACCOUNT_URL))
                .andRespond(withSuccess("{\"displayName\":\"A\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    /** 스코프가 모자라면 401·403이 온다. 연동을 만들지 않고 실패로 끝낸다. */
    @Test
    void failsWhenTheProviderRejectsTheAccessToken() {
        server.expect(requestTo(WEBEX_ACCOUNT_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }
}
