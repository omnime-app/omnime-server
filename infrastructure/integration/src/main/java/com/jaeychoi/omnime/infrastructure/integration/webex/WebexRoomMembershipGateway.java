package com.jaeychoi.omnime.infrastructure.integration.webex;

import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Webex 사람이 지금 그 방의 구성원인지 List Memberships로 묻는다
 * ({@code GET /v1/memberships?roomId=&personId=}, 문서:
 * https://developer.webex.com/docs/api/v1/memberships/list-memberships). 스코프는 이미 받는
 * {@code spark:memberships_read}다.
 *
 * <p><b>그 사람 자신의 토큰으로 묻는다.</b> 남의 토큰으로 남의 멤버십을 보지 않는다. 연동 계정
 * ({@code externalAccountId})이 {@code people/me}의 id라 그대로 {@code personId}가 된다.
 *
 * <p>200에 그 방·그 사람의 멤버십이 있으면 참, 없으면 거짓이다. 그 밖의 응답(401·403·404·5xx)은 무엇을 뜻하는지
 * 문서가 이 경우에 대해 말하지 않으므로 "아니다"로 읽지 않고 "답하지 못했다"로 올린다. 부르는 쪽이 이번
 * 메시지에서 그 사람을 빼고, 그 답은 기억하지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
final class WebexRoomMembershipGateway implements RoomMembershipGateway {

    private final RestClient restClient;
    private final String membershipUrl;

    @Override
    public String providerKey() {
        return WebexInboundEventGateway.PROVIDER_KEY;
    }

    @Override
    public boolean isMember(IntegrationConnection connection, String externalRoomId) {
        WebexMemberships memberships;
        try {
            memberships = restClient
                    .get()
                    .uri(membershipUrl, Map.of("roomId", externalRoomId, "personId", connection.externalAccountId()))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + connection.accessToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(WebexMemberships.class);
        } catch (RestClientResponseException e) {
            log.warn("webex membership endpoint answered {}", e.getStatusCode().value());
            throw new RoomMembershipUnavailableException(
                    "webex membership endpoint answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new RoomMembershipUnavailableException("webex membership endpoint could not be reached", e);
        }
        if (memberships == null) {
            throw new RoomMembershipUnavailableException("webex membership endpoint answered with no body");
        }
        return memberships.includes(externalRoomId, connection.externalAccountId());
    }
}
