package com.jaeychoi.omnime.infrastructure.security;

import static com.jaeychoi.omnime.infrastructure.security.IntegrationPropertiesFixture.DISCORD_BOT_TOKEN;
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
     * Discord의 방은 채널이고 두 단계로 얻는다. 사용자 토큰으로 여는 것은 길드(서버) 목록까지이고,
     * 그 안의 채널은 앱의 봇 토큰으로 묻는다 — 채널 목록을 여는 OAuth 스코프가 문서의 스코프 표에
     * 없다. 접두사도 {@code Bearer}가 아니라 {@code Bot}이다.
     *
     * <p>이름에 길드 이름을 붙인다. {@code general}은 서버마다 있어서 채널 이름만으로는 목록에서
     * 무엇을 고르는지 알 수 없다.
     */
    @Test
    void asksForTheChannelsOfEachGuildWithTheBotToken() {
        server.expect(requestTo(DISCORD_ROOMS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer discord-access-1"))
                .andRespond(withSuccess(
                        """
                        [
                          { "id": "80351110224678912", "name": "1337 Krew" },
                          { "id": "80351110224678913", "name": "잡담방" }
                        ]
                        """,
                        MediaType.APPLICATION_JSON));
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
        server.expect(requestTo("https://discord.com/api/v10/guilds/80351110224678913/channels"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bot " + DISCORD_BOT_TOKEN))
                .andRespond(withSuccess(
                        "[{ \"id\": \"41771983423143939\", \"name\": \"general\", \"type\": 0 }]",
                        MediaType.APPLICATION_JSON));

        List<IntegrationRoom> rooms = lookup.lookup("discord", "discord-access-1");

        server.verify();
        assertThat(rooms)
                .containsExactly(
                        new IntegrationRoom("41771983423143937", "1337 Krew / general"),
                        new IntegrationRoom("41771983423143938", "1337 Krew / 공지"),
                        new IntegrationRoom("41771983423143939", "잡담방 / general"));
    }

    /**
     * 메시지가 오가지 않는 채널은 버린다. 음성(2)·카테고리(4)·스테이지(13)에는 우리가 읽을 메시지가
     * 없고, 포럼(15)은 문서상 스레드만 담는데 이 엔드포인트는 스레드를 주지 않는다. 고를 수 없는 것을
     * 목록에 보여 주면 사용자는 고장으로 읽는다.
     */
    @Test
    void keepsOnlyTheChannelTypesThatCarryMessages() {
        server.expect(requestTo(DISCORD_ROOMS_URL))
                .andRespond(withSuccess("[{ \"id\": \"g-1\", \"name\": \"서버\" }]", MediaType.APPLICATION_JSON));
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

        assertThat(lookup.lookup("discord", "discord-access-1"))
                .containsExactly(
                        new IntegrationRoom("c-0", "서버 / text"), new IntegrationRoom("c-5", "서버 / announcement"));
    }

    /**
     * 봇이 들어가 있지 않은 서버는 403·404로 답한다. 사용자가 그 서버에는 봇을 넣지 않기로 한 것이고
     * 실패가 아니므로 조용히 건너뛴다 — 여기서 예외를 올리면 봇이 들어간 서버의 채널까지 못 보게 된다.
     */
    @Test
    void skipsGuildsTheBotIsNotIn() {
        server.expect(requestTo(DISCORD_ROOMS_URL))
                .andRespond(withSuccess(
                        """
                        [
                          { "id": "g-1", "name": "봇 없는 서버" },
                          { "id": "g-2", "name": "봇 있는 서버" }
                        ]
                        """,
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-2/channels"))
                .andRespond(withSuccess(
                        "[{ \"id\": \"c-1\", \"name\": \"general\", \"type\": 0 }]", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("discord", "discord-access-1"))
                .containsExactly(new IntegrationRoom("c-1", "봇 있는 서버 / general"));
    }

    /**
     * 봇 토큰이 거절되는 것은 우리 설정 문제이지 사용자가 동의를 거둔 것이 아니다. 이걸 재동의로 읽으면
     * 봇 토큰 하나가 잘못된 날 연동한 사용자 전원이 이유 없이 다시 동의 화면을 본다.
     */
    @Test
    void doesNotReadARejectedBotTokenAsARejectedUserConsent() {
        server.expect(requestTo(DISCORD_ROOMS_URL))
                .andRespond(withSuccess("[{ \"id\": \"g-1\", \"name\": \"서버\" }]", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://discord.com/api/v10/guilds/g-1/channels"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThatThrownBy(() -> lookup.lookup("discord", "discord-access-1"))
                .isInstanceOf(IntegrationRoomsUnavailableException.class);
    }

    /** 서버에 하나도 속하지 않은 것은 실패가 아니다. 채널을 물을 곳도 없으므로 빈 목록으로 끝난다. */
    @Test
    void readsAnEmptyDiscordGuildArrayAsAnEmptyList() {
        server.expect(requestTo(DISCORD_ROOMS_URL)).andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(lookup.lookup("discord", "discord-access-1")).isEmpty();
        server.verify();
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
