package com.jaeychoi.omnime.infrastructure.integration.webex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionStatus;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;

/**
 * Webex List Memberships로 그 사람이 지금 그 방에 있는지 묻는다. 그 사람 자신의 토큰으로, 방과 사람을 둘 다
 * 걸어서. 문서가 답해 준 것(200의 멤버십 유무)만 참·거짓으로 읽고 나머지는 "답하지 못했다"다.
 */
class WebexRoomMembershipGatewayTest {

    private static final String URL = "https://webexapis.com/v1/memberships?roomId={roomId}&personId={personId}";
    private static final String PERSON = "person-1";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final WebexRoomMembershipGateway gateway = new WebexRoomMembershipGateway(builder.build(), URL);

    @Test
    void answersYesWhenTheRoomListsThePersonAsAMember() {
        server.expect(requestTo("https://webexapis.com/v1/memberships?roomId=room-1&personId=person-1"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer access-1"))
                .andRespond(withSuccess(
                        """
                        {"items": [{"id": "m-1", "roomId": "room-1", "personId": "person-1"}]}
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.isMember(connection(), "room-1")).isTrue();
        server.verify();
    }

    /** 방을 나간 사람은 멤버십이 없다. */
    @Test
    void answersNoForAPersonWhoLeftTheRoom() {
        server.expect(requestTo("https://webexapis.com/v1/memberships?roomId=room-1&personId=person-1"))
                .andRespond(withSuccess("{\"items\": []}", MediaType.APPLICATION_JSON));

        assertThat(gateway.isMember(connection(), "room-1")).isFalse();
    }

    /** 필터가 무시돼 다른 사람의 멤버십이 와도 그것으로 참이 되지 않는다. */
    @Test
    void doesNotCountSomeoneElsesMembership() {
        server.expect(requestTo("https://webexapis.com/v1/memberships?roomId=room-1&personId=person-1"))
                .andRespond(withSuccess(
                        "{\"items\": [{\"roomId\": \"room-1\", \"personId\": \"person-2\"}]}",
                        MediaType.APPLICATION_JSON));

        assertThat(gateway.isMember(connection(), "room-1")).isFalse();
    }

    /** 문서가 이 경우에 대해 말하지 않는 응답은 "아니다"가 아니라 "답하지 못했다"다 — 기억되지 않는다. */
    @Test
    void reportsAnyOtherAnswerAsUnanswered() {
        server.expect(requestTo("https://webexapis.com/v1/memberships?roomId=room-1&personId=person-1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> gateway.isMember(connection(), "room-1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    @Test
    void reportsAProviderFailureAsUnanswered() {
        server.expect(requestTo("https://webexapis.com/v1/memberships?roomId=room-1&personId=person-1"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> gateway.isMember(connection(), "room-1"))
                .isInstanceOf(RoomMembershipUnavailableException.class);
    }

    private static IntegrationConnection connection() {
        return new IntegrationConnection(
                UUID.randomUUID(),
                UUID.randomUUID(),
                java.util.UUID.randomUUID(),
                "webex",
                PERSON,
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
