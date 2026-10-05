package com.jaeychoi.omnime.infrastructure.integration.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;

/**
 * Slack 사람이 지금 그 채널에 있는지, 그 사람의 토큰으로 {@code users.conversations}를 쪽마다 넘겨 찾는다. 끝까지
 * 보고 없으면 "없다", 끝까지 보지 못했으면 "답하지 못했다"다.
 */
class SlackRoomMembershipGatewayTest {

    private static final String URL =
            "https://slack.com/api/users.conversations?types=public_channel,private_channel,mpim&limit=200";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final SlackRoomMembershipGateway gateway = new SlackRoomMembershipGateway(builder.build(), URL);

    /** 다음 쪽 커서는 엄격하게 인코딩해 붙인다. base64의 '+'가 공백으로 읽히면 엉뚱한 쪽이 온다. */
    @Test
    void findsTheChannelOnALaterPage() {
        server.expect(requestTo(URL))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer xoxp-1"))
                .andRespond(withSuccess(
                        """
                        {"ok": true, "channels": [{"id": "C0"}], "response_metadata": {"next_cursor": "dXNl+cjo="}}
                        """,
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL + "&cursor=dXNl%2Bcjo%3D"))
                .andRespond(withSuccess(
                        """
                        {"ok": true, "channels": [{"id": "C1"}], "response_metadata": {"next_cursor": ""}}
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.isMember(connection(), "C1")).isTrue();
        server.verify();
    }

    /** 끝까지 봤는데 없다. 채널을 나간 사람이다. */
    @Test
    void answersNoForAUserWhoLeftTheChannel() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess(
                        "{\"ok\": true, \"channels\": [{\"id\": \"C0\"}], \"response_metadata\": {\"next_cursor\": \"\"}}",
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.isMember(connection(), "C1")).isFalse();
    }

    /** Slack은 실패도 200에 ok=false로 싣는다. "없다"로 읽지 않는다. */
    @Test
    void reportsOkFalseAsUnanswered() {
        server.expect(requestTo(URL))
                .andRespond(withSuccess("{\"ok\": false, \"error\": \"ratelimited\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.isMember(connection(), "C1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    /** 쪽 수 상한까지 끝나지 않으면 끝까지 보지 못한 것이다. "없다"고 말하지 않는다. */
    @Test
    void reportsAListThatDoesNotEndAsUnanswered() {
        server.expect(times(1), requestTo(URL))
                .andRespond(withSuccess(
                        "{\"ok\": true, \"channels\": [], \"response_metadata\": {\"next_cursor\": \"next\"}}",
                        MediaType.APPLICATION_JSON));
        server.expect(times(SlackRoomMembershipGateway.MAX_PAGES - 1), requestTo(URL + "&cursor=next"))
                .andRespond(withSuccess(
                        "{\"ok\": true, \"channels\": [], \"response_metadata\": {\"next_cursor\": \"next\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> gateway.isMember(connection(), "C1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    private static IntegrationConnection connection() {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "slack",
                "T1:U1",
                null,
                "회사",
                IntegrationConnectionStatus.CONNECTED,
                "xoxp-1",
                null,
                null,
                null,
                Instant.EPOCH,
                null,
                null,
                null);
    }
}
