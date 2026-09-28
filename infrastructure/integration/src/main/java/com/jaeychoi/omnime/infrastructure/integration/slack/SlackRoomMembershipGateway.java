package com.jaeychoi.omnime.infrastructure.integration.slack;

import java.net.URI;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Slack 사람이 지금 그 채널의 구성원인지, 그 사람 자신의 토큰으로 {@code users.conversations}를 불러 본다
 * (문서: https://docs.slack.dev/reference/methods/users.conversations — "List conversations the calling user
 * is a member of."). 스코프는 방 목록을 열 때 이미 받는 {@code channels:read}·{@code groups:read}·
 * {@code mpim:read}다 — 새로 받지 않는다.
 *
 * <p>{@code conversations.members}를 쓰지 않은 이유: 사람이 많은 공개 채널은 구성원 목록이 수천 쪽이지만, 한
 * 사람이 속한 채널 목록은 대개 짧다. 그리고 그 문서는 비공개 채널에서 호출자가 구성원이 아닐 때 어떻게
 * 답하는지 말하지 않는다.
 *
 * <p>쪽을 넘기며 찾다가 있으면 참, 끝까지 없으면 거짓이다. {@code ok=false}(토큰 거절·한도 등)나 쪽 수 상한에
 * 닿은 것은 "답하지 못했다"로 올린다 — 끝까지 보지 못하고 "없다"고 말하지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class SlackRoomMembershipGateway implements RoomMembershipGateway {

    /** 쪽당 200개(문서 권장 상한) × 25쪽. 이보다 많은 채널에 든 사람은 답하지 못한 것으로 둔다. */
    static final int MAX_PAGES = 25;

    private final RestClient restClient;
    private final String membershipUrl;

    @Override
    public String providerKey() {
        return SlackInboundEventGateway.PROVIDER_KEY;
    }

    @Override
    public boolean isMember(IntegrationConnection connection, String externalRoomId) {
        String cursor = "";
        for (int page = 0; page < MAX_PAGES; page++) {
            SlackConversationsPage conversations = read(connection, cursor);
            if (conversations.contains(externalRoomId)) {
                return true;
            }
            cursor = conversations.nextCursor();
            if (cursor.isBlank()) {
                return false;
            }
        }
        throw new RoomMembershipUnavailableException(
                "slack conversation list did not end within " + MAX_PAGES + " pages");
    }

    private SlackConversationsPage read(IntegrationConnection connection, String cursor) {
        URI uri = cursor.isBlank()
                ? UriComponentsBuilder.fromUriString(membershipUrl).build().toUri()
                // 커서는 변수로 넣어야 엄격하게 인코딩된다. base64라 '+'·'='가 섞이고, 그대로 두면 '+'가 공백으로 읽힌다.
                : UriComponentsBuilder.fromUriString(membershipUrl)
                        .queryParam("cursor", "{cursor}")
                        .encode()
                        .buildAndExpand(cursor)
                        .toUri();
        SlackConversationsPage conversations;
        try {
            conversations = restClient
                    .get()
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.accessToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(SlackConversationsPage.class);
        } catch (RestClientResponseException e) {
            log.warn("slack membership endpoint answered {}", e.getStatusCode().value());
            throw new RoomMembershipUnavailableException(
                    "slack membership endpoint answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new RoomMembershipUnavailableException("slack membership endpoint could not be reached", e);
        }
        if (conversations == null) {
            throw new RoomMembershipUnavailableException("slack membership endpoint answered with no body");
        }
        if (conversations.isFailure()) {
            log.warn("slack membership endpoint answered ok=false with {}", conversations.error());
            throw new RoomMembershipUnavailableException(
                    "slack membership endpoint answered ok=false with " + conversations.error());
        }
        return conversations;
    }
}
