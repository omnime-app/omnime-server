package com.jaeychoi.omnime.infrastructure.security;

import static com.jaeychoi.omnime.infrastructure.security.IntegrationPropertiesFixture.DISCORD_ROOMS_URL;
import static com.jaeychoi.omnime.infrastructure.security.IntegrationPropertiesFixture.WEBEX_ROOMS_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.IntegrationRoomsUnavailableException;

/**
 * 방 목록 조회의 계약. 응답에서 무엇을 읽는지와, 어떤 실패를 "다시 연결해야 한다"로 읽는지를 고정한다 —
 * 이 구분이 틀리면 제공자가 잠깐 흔들린 날 멀쩡한 연동이 전부 재동의 상태로 떨어진다.
 */
class HttpIntegrationRoomLookupTest {

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final HttpIntegrationRoomLookup lookup =
            new HttpIntegrationRoomLookup(builder.build(), IntegrationPropertiesFixture.allProviders());

    /** Webex는 {@code items[].id} / {@code items[].title}을 준다. 나머지 필드는 우리가 쓸 일이 없다. */
    @Test
    void readsTheWebexShapedRoomList() {
        server.expect(requestTo(WEBEX_ROOMS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess(
                        """
                        {
                          "items": [
                            {
                              "id": "Y2lzY29zcGFyazovL3VzL1JPT00vMQ",
                              "title": "Project Unicorn - Sprint 0",
                              "type": "group",
                              "isLocked": true,
                              "lastActivity": "2016-04-21T19:12:48.920Z"
                            },
                            { "id": "Y2lzY29zcGFyazovL3VzL1JPT00vMg", "title": "잡담", "type": "direct" }
                          ]
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = lookup.lookup("webex", "access-1");

        server.verify();
        assertThat(rooms)
                .containsExactly(
                        new IntegrationRoom("Y2lzY29zcGFyazovL3VzL1JPT00vMQ", "Project Unicorn - Sprint 0"),
                        new IntegrationRoom("Y2lzY29zcGFyazovL3VzL1JPT00vMg", "잡담"));
    }

    /**
     * Discord의 "방"은 길드(서버)다. user 토큰으로 채널 목록을 여는 스코프가 문서에 없어 서버 단위까지만
     * 간다. 응답은 감싸는 객체 없이 최상위가 배열이고 이름은 {@code name}에 온다.
     */
    @Test
    void readsTheDiscordGuildListFromARootLevelArray() {
        server.expect(requestTo(DISCORD_ROOMS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer discord-access-1"))
                .andRespond(withSuccess(
                        """
                        [
                          {
                            "id": "80351110224678912",
                            "name": "1337 Krew",
                            "icon": "8342729096ea3675442027381ff50dfe",
                            "owner": true,
                            "permissions": "36953089"
                          },
                          { "id": "80351110224678913", "name": "잡담방" }
                        ]
                        """,
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = lookup.lookup("discord", "discord-access-1");

        server.verify();
        assertThat(rooms)
                .containsExactly(
                        new IntegrationRoom("80351110224678912", "1337 Krew"),
                        new IntegrationRoom("80351110224678913", "잡담방"));
    }

    /** 서버에 하나도 속하지 않은 것은 실패가 아니다. 빈 배열을 빈 목록으로 읽는다. */
    @Test
    void readsAnEmptyDiscordGuildArrayAsAnEmptyList() {
        server.expect(requestTo(DISCORD_ROOMS_URL)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("discord", "discord-access-1")).isEmpty();
    }

    /** 방이 하나도 없는 것은 실패가 아니다. 빈 목록을 그대로 돌려준다. */
    @Test
    void readsAnEmptyRoomListAsAnEmptyList() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withSuccess("{\"items\":[]}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1")).isEmpty();
    }

    /** 이름 없는 항목은 화면에서 무엇인지 알 수 없다. 보여줄 이유가 없으므로 버린다. */
    @Test
    void dropsRoomsWithoutANameOrId() {
        server.expect(requestTo(WEBEX_ROOMS_URL))
                .andRespond(withSuccess(
                        "{\"items\":[{\"id\":\"room-1\"},{\"title\":\"이름만\"},{\"id\":\"room-2\",\"title\":\"둘 다\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("webex", "access-1")).containsExactly(new IntegrationRoom("room-2", "둘 다"));
    }

    /** 401은 이 토큰으로는 안 된다는 뜻이다. 다시 시도해도 같은 답이므로 재동의로 읽는다. */
    @Test
    void readsAnUnauthorizedAnswerAsARejectedAccessToken() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    @Test
    void readsAForbiddenAnswerAsARejectedAccessToken() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    /** 5xx는 제공자 사정이다. 연동 상태를 건드릴 근거가 아니다. */
    @Test
    void readsAServerErrorAsATransientFailure() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 429는 잠시 후 다시 물으면 되는 실패다. 재동의로 읽으면 사용자가 이유 없이 다시 로그인한다. */
    @Test
    void readsRateLimitingAsATransientFailure() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> lookup.lookup("webex", "access-1"))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 주소를 설정하지 않은 제공자는 호출 자체가 잘못이다. 빈 목록으로 감추지 않는다. */
    @Test
    void refusesToGuessTheEndpointForAProviderWithoutARoomsUrl() {
        assertThatThrownBy(() -> lookup.lookup("slack", "xoxp-user-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rooms-url");
    }
}
