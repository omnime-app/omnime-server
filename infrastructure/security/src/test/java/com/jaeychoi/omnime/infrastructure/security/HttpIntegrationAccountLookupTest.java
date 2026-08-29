package com.jaeychoi.omnime.infrastructure.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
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

import com.jaeychoi.omnime.domain.integration.IntegrationIdentity;
import com.jaeychoi.omnime.domain.integration.IntegrationTokenExchangeFailedException;

/**
 * 연동 계정 확인의 계약. id_token을 쓰지 않는 대신 액세스 토큰으로 제공자에게 직접 묻는다.
 *
 * <p>Webex는 {@code id}/{@code emails[]}를, OIDC userinfo를 쓰는 제공자는 {@code sub}/{@code email}을
 * 준다. 둘 다 읽어야 제공자를 늘릴 때 어댑터를 새로 만들지 않는다.
 */
class HttpIntegrationAccountLookupTest {

    private static final String ACCOUNT_URL = "https://webexapis.com/v1/people/me";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpIntegrationAccountLookup lookup = new HttpIntegrationAccountLookup(builder.build(), properties());

    @Test
    void readsTheWebexShapedAccount() {
        server.expect(requestTo(ACCOUNT_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess(
                        "{\"id\":\"webex-user-1\",\"emails\":[\"a@example.com\"],\"displayName\":\"A\"}",
                        MediaType.APPLICATION_JSON));

        IntegrationIdentity identity = lookup.lookup("webex", "access-1");

        server.verify();
        assertThat(identity).isEqualTo(new IntegrationIdentity("webex-user-1", "a@example.com"));
    }

    @Test
    void readsTheOidcUserinfoShapedAccount() {
        server.expect(requestTo(ACCOUNT_URL))
                .andRespond(
                        withSuccess("{\"sub\":\"user-9\",\"email\":\"b@example.com\"}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1")).isEqualTo(new IntegrationIdentity("user-9", "b@example.com"));
    }

    /** 이메일은 없을 수 있다. 계정을 특정하는 것은 id이므로 그것만 있으면 연동은 성립한다. */
    @Test
    void acceptsAnAccountWithoutAnEmail() {
        server.expect(requestTo(ACCOUNT_URL))
                .andRespond(withSuccess("{\"id\":\"webex-user-1\"}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1")).isEqualTo(new IntegrationIdentity("webex-user-1", null));
    }

    @Test
    void failsWhenTheResponseCarriesNoAccountId() {
        server.expect(requestTo(ACCOUNT_URL))
                .andRespond(withSuccess("{\"displayName\":\"A\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
    }

    /** 스코프가 모자라면 401·403이 온다. 연동을 만들지 않고 실패로 끝낸다. */
    @Test
    void failsWhenTheProviderRejectsTheAccessToken() {
        server.expect(requestTo(ACCOUNT_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationTokenExchangeFailedException.class);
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
                                URI.create("https://webexapis.com/v1/access_token"),
                                null,
                                URI.create(ACCOUNT_URL),
                                List.of("spark:people_read"))));
    }
}
