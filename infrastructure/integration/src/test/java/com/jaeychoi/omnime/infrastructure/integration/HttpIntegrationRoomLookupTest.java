package com.jaeychoi.omnime.infrastructure.integration;

import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.BAND_ROOMS_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.DISCORD_BOT_TOKEN;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.SLACK_ROOMS_URL;
import static com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture.WEBEX_ROOMS_URL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationAccessTokenRejectedException;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoom;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomsUnavailableException;

/**
 * 방 목록 조회의 계약. 어느 주소를 무슨 토큰으로 부르는지, 응답에서 무엇을 읽는지, 어떤 실패를 "다시
 * 연결해야 한다"로 읽는지를 고정한다 — 마지막 구분이 틀리면 제공자가 잠깐 흔들린 날 멀쩡한 연동이 전부
 * 재동의 상태로 떨어진다.
 *
 * <p>목록은 언제나 <b>그 연동의 것</b>이어야 한다. 인가가 계정에 걸리는 제공자(Webex·Slack)에게 그것은
 * 계정이 참여 중인 방이고, 공간에 걸리는 제공자(Discord)에게는 그 서버 안의 채널이다.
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

        List<IntegrationRoom> rooms = lookup.lookup(connection("webex", "webex-user-1", "access-1"));

        server.verify();
        assertThat(rooms)
                .containsExactly(
                        new IntegrationRoom("Y2lzY29zcGFyazovL3VzL1JPT00vMQ", "Project Unicorn - Sprint 0"),
                        new IntegrationRoom("Y2lzY29zcGFyazovL3VzL1JPT00vMg", "잡담"));
    }

    /**
     * Slack은 같은 배열을 {@code channels}로 감싸고 실패를 HTTP 200에 {@code ok=false}로 싣는다. 방이 곧
     * 대화이므로 한 단계로 끝난다 — 채널 엔드포인트를 부르지 않는다.
     */
    @Test
    void readsTheSlackShapedRoomListWithoutAskingForChannels() {
        RestClient.Builder slackBuilder = RestClient.builder();
        MockRestServiceServer slackServer =
                MockRestServiceServer.bindTo(slackBuilder).build();
        HttpIntegrationRoomLookup slackLookup = new HttpIntegrationRoomLookup(
                slackBuilder.build(),
                IntegrationPropertiesFixture.properties(
                        "slack", IntegrationPropertiesFixture.slackListingRoomsAt(URI.create(SLACK_ROOMS_URL))));
        slackServer
                .expect(requestTo(SLACK_ROOMS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer xoxp-user-1"))
                .andRespond(withSuccess(
                        """
                        {
                          "ok": true,
                          "channels": [
                            { "id": "C012AB3CD", "name": "general" },
                            { "id": "C061EG9T2", "name": "잡담" }
                          ]
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = slackLookup.lookup(connection("slack", "T012AB3C4-U061F7AUR", "xoxp-user-1"));

        slackServer.verify();
        assertThat(rooms)
                .containsExactly(new IntegrationRoom("C012AB3CD", "general"), new IntegrationRoom("C061EG9T2", "잡담"));
    }

    /**
     * 방이 계정의 것인 제공자에게 연동이 무엇을 가리키는지는 상관이 없다. 같은 계정 주소를 각자의
     * 토큰으로 부를 뿐이다 — Discord를 길드 단위로 바꾸면서 이쪽 요청이 한 글자도 달라지면 안 된다.
     */
    @Test
    void keepsAskingTheAccountRoomEndpointForProvidersWithoutAChannelEndpoint() {
        server.expect(requestTo(WEBEX_ROOMS_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(
                        withSuccess("{\"items\":[{\"id\":\"room-1\",\"title\":\"첫째\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(WEBEX_ROOMS_URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-2"))
                .andRespond(
                        withSuccess("{\"items\":[{\"id\":\"room-2\",\"title\":\"둘째\"}]}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .containsExactly(new IntegrationRoom("room-1", "첫째"));
        assertThat(lookup.lookup(connection("webex", "webex-user-2", "access-2")))
                .containsExactly(new IntegrationRoom("room-2", "둘째"));
        server.verify();
    }

    /**
     * Discord 연동 하나는 봇이 들어간 서버(길드) 하나다. 그러므로 방 목록은 그 길드의 채널이고, 길드
     * id는 연동 행에 이미 있으므로 사용자가 속한 길드 목록을 먼저 묻지 않는다 — 물으면 다른 서버의
     * 채널까지 딸려 들어와 이름과 내용이 어긋나고, 요청도 길드 수만큼 늘어난다. 나가는 요청은 하나뿐이다.
     *
     * <p>그 하나는 사용자 토큰이 아니라 앱의 봇 토큰으로 간다 — 채널 목록을 여는 OAuth 스코프가 문서의
     * 스코프 표에 없다. 접두사도 {@code Bearer}가 아니라 {@code Bot}이다.
     */
    @Test
    void asksOnlyForTheChannelsOfTheGuildTheConnectionPointsAt() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/80351110224678912/channels"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bot " + DISCORD_BOT_TOKEN))
                .andRespond(withSuccess(
                        """
                        [
                          { "id": "41771983423143937", "name": "general", "type": 0 },
                          { "id": "41771983423143938", "name": "공지", "type": 5 }
                        ]
                        """,
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = lookup.lookup(connection("discord", "80351110224678912", "discord-access-1"));

        server.verify();
        assertThat(rooms)
                .containsExactly(
                        new IntegrationRoom("41771983423143937", "general"),
                        new IntegrationRoom("41771983423143938", "공지"));
    }

    /**
     * 같은 사용자가 서버를 둘 붙이면 연동도 둘이고 목록도 둘이다. 하나를 열었는데 다른 서버의 채널이
     * 섞여 보이면 사용자는 이름과 내용이 어긋난 목록에서 잘못된 방을 고르게 된다.
     */
    @Test
    void givesTwoConnectionsTheChannelsOfTheirOwnGuild() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withSuccess(
                        "[{ \"id\": \"c-1\", \"name\": \"소마고치-일정\", \"type\": 0 }]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-2/channels"))
                .andRespond(withSuccess(
                        "[{ \"id\": \"c-2\", \"name\": \"omnime-공지\", \"type\": 0 }]", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("discord", "g-1", "discord-access-1")))
                .containsExactly(new IntegrationRoom("c-1", "소마고치-일정"));
        assertThat(lookup.lookup(connection("discord", "g-2", "discord-access-2")))
                .containsExactly(new IntegrationRoom("c-2", "omnime-공지"));
        server.verify();
    }

    /**
     * 메시지가 오가지 않는 채널은 버린다. 음성(2)·카테고리(4)·스테이지(13)에는 우리가 읽을 메시지가
     * 없고, 포럼(15)은 문서상 스레드만 담는데 이 엔드포인트는 스레드를 주지 않는다. 고를 수 없는 것을
     * 목록에 보여 주면 사용자는 고장으로 읽는다.
     */
    @Test
    void keepsOnlyTheChannelTypesThatCarryMessages() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withSuccess(
                        """
                        [
                          { "id": "c-0", "name": "text", "type": 0 },
                          { "id": "c-2", "name": "voice", "type": 2 },
                          { "id": "c-4", "name": "카테고리", "type": 4 },
                          { "id": "c-5", "name": "announcement", "type": 5 },
                          { "id": "c-13", "name": "stage", "type": 13 },
                          { "id": "c-15", "name": "forum", "type": 15 },
                          { "id": "c-none", "name": "타입 없음" }
                        ]
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("discord", "g-1", "discord-access-1")))
                .containsExactly(new IntegrationRoom("c-0", "text"), new IntegrationRoom("c-5", "announcement"));
    }

    /**
     * 봇이 서버에서 빠지면 403·404로 답한다. 봇이 없는 서버에는 우리가 읽을 수 있는 채널이 하나도 없으므로
     * 빈 목록이 정확한 답이다 — 여기서 예외를 올리면 사용자가 선택을 고칠 화면조차 열지 못한다.
     */
    @Test
    void returnsNoRoomsWhenTheBotIsNoLongerInTheGuild() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(lookup.lookup(connection("discord", "g-1", "discord-access-1")))
                .isEmpty();
    }

    /**
     * 봇 토큰이 거절되는 것은 우리 설정 문제이지 사용자가 동의를 거둔 것이 아니다. 이걸 재동의로 읽으면
     * 봇 토큰 하나가 잘못된 날 연동한 사용자 전원이 이유 없이 다시 동의 화면을 본다.
     */
    @Test
    void doesNotReadARejectedBotTokenAsARejectedUserConsent() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup(connection("discord", "g-1", "discord-access-1")))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 채널이 하나도 없는 서버는 실패가 아니다. 빈 목록으로 끝난다. */
    @Test
    void readsAnEmptyChannelArrayAsAnEmptyList() {
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("discord", "g-1", "discord-access-1")))
                .isEmpty();
        server.verify();
    }

    /** 방이 하나도 없는 것은 실패가 아니다. 빈 목록을 그대로 돌려준다. */
    @Test
    void readsAnEmptyRoomListAsAnEmptyList() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withSuccess("{\"items\":[]}", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .isEmpty();
    }

    /** 이름 없는 항목은 화면에서 무엇인지 알 수 없다. 보여줄 이유가 없으므로 버린다. */
    @Test
    void dropsRoomsWithoutANameOrId() {
        server.expect(requestTo(WEBEX_ROOMS_URL))
                .andRespond(withSuccess(
                        "{\"items\":[{\"id\":\"room-1\"},{\"title\":\"이름만\"},{\"id\":\"room-2\",\"title\":\"둘 다\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .containsExactly(new IntegrationRoom("room-2", "둘 다"));
    }

    /**
     * 밴드는 방이 곧 사용자가 가입한 밴드다. {@code GET /v2.1/bands}는 토큰을 쿼리로 받고 목록을
     * {@code result_data.bands[]}에 {@code band_key}/{@code name}으로 싣는다.
     */
    @Test
    void readsTheBandListWithTheTokenInTheQuery() {
        server.expect(requestTo(BAND_ROOMS_URL + "?access_token=band-access-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(
                        """
                        {
                          "result_code": 1,
                          "result_data": {
                            "bands": [
                              {
                                "name": "우리 가족",
                                "band_key": "AAAbBbMeQkvW5o6G7uFm9kVh",
                                "cover": "http://coresos.phinf.naver.net/a.jpg",
                                "member_count": 4
                              },
                              { "name": "", "band_key": "AADgiaZXKf4wF1W0qLzQHJTg" },
                              { "name": "등산 모임", "band_key": "AABFfA3Pjo7dM8ttr7Y1WS0v" }
                            ]
                          }
                        }
                        """,
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = lookup.lookup(connection("naver-band", "band-user-1", "band-access-1"));

        server.verify();
        assertThat(rooms)
                .as("이름이 없는 밴드는 고를 수 없으니 뺀다")
                .containsExactly(
                        new IntegrationRoom("AAAbBbMeQkvW5o6G7uFm9kVh", "우리 가족"),
                        new IntegrationRoom("AABFfA3Pjo7dM8ttr7Y1WS0v", "등산 모임"));
    }

    /**
     * 밴드는 토큰 거절을 HTTP 200에 {@code result_code=10401}로 말한다(문서: "no access token exists or it has
     * expired"). 이것만 재동의로 읽는다 — 호출 한도(1001~1003) 같은 다른 코드까지 그렇게 읽으면 잠깐의
     * 제한에 멀쩡한 연동이 끊긴다.
     */
    @Test
    void readsTheBandUnauthorizedCodeAsARejectedAccessToken() {
        server.expect(requestTo(BAND_ROOMS_URL + "?access_token=band-access-1"))
                .andRespond(withSuccess("{\"result_code\":10401,\"result_data\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup(connection("naver-band", "band-user-1", "band-access-1")))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    @Test
    void readsABandQuotaCodeAsATransientFailure() {
        server.expect(requestTo(BAND_ROOMS_URL + "?access_token=band-access-1"))
                .andRespond(withSuccess("{\"result_code\":1001,\"result_data\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> lookup.lookup(connection("naver-band", "band-user-1", "band-access-1")))
                .isInstanceOf(IntegrationRoomsUnavailableException.class)
                .hasMessageContaining("result_code 1001");
    }

    @Test
    void hidesTheBandTokenWhenTheBandListCannotBeReached() {
        server.expect(requestTo(BAND_ROOMS_URL + "?access_token=band-access-1"))
                .andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> lookup.lookup(connection("naver-band", "band-user-1", "band-access-1")))
                .isInstanceOf(IntegrationRoomsUnavailableException.class)
                .hasNoCause()
                .hasMessageNotContaining("band-access-1");
    }

    /** 401은 이 토큰으로는 안 된다는 뜻이다. 다시 시도해도 같은 답이므로 재동의로 읽는다. */
    @Test
    void readsAnUnauthorizedAnswerAsARejectedAccessToken() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    @Test
    void readsAForbiddenAnswerAsARejectedAccessToken() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .isInstanceOf(IntegrationAccessTokenRejectedException.class);
    }

    /** 5xx는 제공자 사정이다. 연동 상태를 건드릴 근거가 아니다. */
    @Test
    void readsAServerErrorAsATransientFailure() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withServerError());

        assertThatThrownBy(() -> lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 429는 잠시 후 다시 물으면 되는 실패다. 재동의로 읽으면 사용자가 이유 없이 다시 로그인한다. */
    @Test
    void readsRateLimitingAsATransientFailure() {
        server.expect(requestTo(WEBEX_ROOMS_URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> lookup.lookup(connection("webex", "webex-user-1", "access-1")))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 주소를 설정하지 않은 제공자는 호출 자체가 잘못이다. 빈 목록으로 감추지 않는다. */
    @Test
    void refusesToGuessTheEndpointForAProviderWithoutARoomsUrl() {
        assertThatThrownBy(() -> lookup.lookup(connection("slack", "T012AB3C4-U061F7AUR", "xoxp-user-1")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rooms-url");
    }

    /** 조회에 쓰이는 값만 채운다. 나머지는 이 클래스가 보지 않는다. */
    private static IntegrationConnection connection(String providerKey, String externalAccountId, String accessToken) {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                providerKey,
                externalAccountId,
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                accessToken,
                "refresh-1",
                null,
                null,
                Instant.parse("2026-08-30T00:00:00Z"),
                null,
                null,
                null);
    }
}
