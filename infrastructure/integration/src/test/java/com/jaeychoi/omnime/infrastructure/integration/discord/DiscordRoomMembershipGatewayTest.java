package com.jaeychoi.omnime.infrastructure.integration.discord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationPropertiesFixture;

/**
 * Discord 연동은 길드를 가리키므로 사람을 먼저 알아내고(그 사람 토큰, {@code /users/@me}), 봇 토큰으로 길드
 * 구성원·길드·채널을 읽어 {@code VIEW_CHANNEL}을 계산한다. 길드를 떠난 것은 404 + 10007로만 확정한다.
 */
class DiscordRoomMembershipGatewayTest {

    private static final String API = "https://discord.com/api/v10";
    private static final String BOT = "Bot discord-bot-token-1";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final DiscordRoomMembershipGateway gateway =
            new DiscordRoomMembershipGateway(builder.build(), IntegrationPropertiesFixture.allProviders(), API);

    @Test
    void answersYesForAGuildMemberWhoCanSeeTheChannel() {
        expectCurrentUser();
        server.expect(requestTo(API + "/guilds/guild-1/members/user-1"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BOT))
                .andRespond(json("{\"roles\": []}"));
        server.expect(requestTo(API + "/guilds/guild-1"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BOT))
                .andRespond(
                        json(
                                "{\"id\": \"guild-1\", \"owner_id\": \"owner-1\", \"roles\": [{\"id\": \"guild-1\", \"permissions\": \"1024\"}]}"));
        server.expect(requestTo(API + "/channels/channel-1"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BOT))
                .andRespond(json("{\"guild_id\": \"guild-1\", \"permission_overwrites\": []}"));

        assertThat(gateway.isMember(connection(), "channel-1")).isTrue();
        server.verify();
    }

    /** 길드를 떠난 사람. 문서의 10007 "Unknown member"만 "아니다"로 읽는다. */
    @Test
    void answersNoForSomeoneWhoLeftTheGuild() {
        expectCurrentUser();
        server.expect(requestTo(API + "/guilds/guild-1/members/user-1"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\": \"Unknown Member\", \"code\": 10007}"));

        assertThat(gateway.isMember(connection(), "channel-1")).isFalse();
    }

    /** 채널 권한이 막혀 있으면 길드에 있어도 볼 수 없다. */
    @Test
    void answersNoForAMemberTheChannelIsHiddenFrom() {
        expectCurrentUser();
        server.expect(requestTo(API + "/guilds/guild-1/members/user-1")).andRespond(json("{\"roles\": []}"));
        server.expect(requestTo(API + "/guilds/guild-1"))
                .andRespond(
                        json(
                                "{\"id\": \"guild-1\", \"owner_id\": \"owner-1\", \"roles\": [{\"id\": \"guild-1\", \"permissions\": \"1024\"}]}"));
        server.expect(requestTo(API + "/channels/channel-1"))
                .andRespond(
                        json(
                                "{\"guild_id\": \"guild-1\", \"permission_overwrites\": [{\"id\": \"guild-1\", \"type\": 0, \"allow\": \"0\", \"deny\": \"1024\"}]}"));

        assertThat(gateway.isMember(connection(), "channel-1")).isFalse();
    }

    /** 다른 404(모르는 길드 등)는 "아니다"가 아니라 "답하지 못했다"다. */
    @Test
    void reportsAnyOtherNotFoundAsUnanswered() {
        expectCurrentUser();
        server.expect(requestTo(API + "/guilds/guild-1/members/user-1"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\": \"Unknown Guild\", \"code\": 10004}"));

        assertThatThrownBy(() -> gateway.isMember(connection(), "channel-1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    @Test
    void reportsAProviderFailureAsUnanswered() {
        server.expect(requestTo(API + "/users/@me")).andRespond(withServerError());

        assertThatThrownBy(() -> gateway.isMember(connection(), "channel-1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    private void expectCurrentUser() {
        server.expect(requestTo(API + "/users/@me"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(json("{\"id\": \"user-1\", \"username\": \"somagochi\"}"));
    }

    private static org.springframework.test.web.client.response.DefaultResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private static IntegrationConnection connection() {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "discord",
                "guild-1",
                null,
                null,
                IntegrationConnectionStatus.CONNECTED,
                "access-1",
                "refresh-1",
                null,
                null,
                Instant.EPOCH,
                null,
                null,
                null);
    }
}
