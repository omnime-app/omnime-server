package com.jaeychoi.omnime.infrastructure.integration.discord;

import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnection;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipGateway;
import com.jaeychoi.omnime.domain.integration.message.membership.RoomMembershipUnavailableException;
import com.jaeychoi.omnime.infrastructure.integration.IntegrationProperties;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Discord 연동을 붙인 사람이 지금 그 채널을 볼 수 있는지 확인한다 — 길드에 아직 있는지와 그 채널의
 * {@code VIEW_CHANNEL} 권한을 함께 본다.
 *
 * <p>Discord 연동은 사람이 아니라 길드를 가리키므로 먼저 사람을 알아낸다. 연동에 저장된 그 사람의 토큰으로
 * {@code GET /users/@me}를 부른다(스코프 {@code identify}, 이미 받는다. 문서:
 * https://docs.discord.com/developers/resources/user#get-current-user). 나머지는 봇 토큰이다 — 봇이 이미
 * {@code VIEW_CHANNEL}로 들어가 있는 길드만 묻는다.
 *
 * <ol>
 *   <li>{@code GET /guilds/{guild.id}/members/{user.id}} — 길드 구성원과 역할
 *       (https://docs.discord.com/developers/resources/guild#get-guild-member). 404에 JSON 코드 10007
 *       "Unknown member"(https://docs.discord.com/developers/topics/opcodes-and-status-codes)면 길드를 떠난
 *       것이다
 *   <li>{@code GET /guilds/{guild.id}} — 주인과 역할별 권한(#get-guild)
 *   <li>{@code GET /channels/{channel.id}} — 채널의 덮어쓰기
 *       (https://docs.discord.com/developers/resources/channel#get-channel)
 * </ol>
 *
 * <p>계산은 {@link DiscordChannelAccess}에 있다. 10007 밖의 모든 실패는 "답하지 못했다"로 올린다.
 */
@Slf4j
@RequiredArgsConstructor
final class DiscordRoomMembershipGateway implements RoomMembershipGateway {

    private static final int UNKNOWN_MEMBER = 10007;

    private final RestClient restClient;
    private final IntegrationProperties properties;
    private final String apiUrl;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CurrentUser(String id) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(Integer code) {}

    @Override
    public String providerKey() {
        return DiscordInboundEventGateway.PROVIDER_KEY;
    }

    @Override
    public boolean isMember(IntegrationConnection connection, String externalRoomId) {
        String botToken =
                properties.provider(DiscordInboundEventGateway.PROVIDER_KEY).botToken();
        if (botToken == null || botToken.isBlank()) {
            throw new RoomMembershipUnavailableException("discord has no bot-token to check channel access with");
        }
        String guildId = connection.externalAccountId();

        CurrentUser user = get("/users/@me", Map.of(), "Bearer " + connection.accessToken(), CurrentUser.class);
        if (user.id() == null || user.id().isBlank()) {
            throw new RoomMembershipUnavailableException("discord current user answered without an id");
        }
        Optional<DiscordChannelAccess.Member> member = find(
                "/guilds/{guildId}/members/{userId}",
                Map.of("guildId", guildId, "userId", user.id()),
                "Bot " + botToken,
                DiscordChannelAccess.Member.class);
        if (member.isEmpty()) {
            return false;
        }
        DiscordChannelAccess.Guild guild = get(
                "/guilds/{guildId}", Map.of("guildId", guildId), "Bot " + botToken, DiscordChannelAccess.Guild.class);
        DiscordChannelAccess.Channel channel = get(
                "/channels/{channelId}",
                Map.of("channelId", externalRoomId),
                "Bot " + botToken,
                DiscordChannelAccess.Channel.class);
        return new DiscordChannelAccess(user.id(), member.get(), guild, channel).canView();
    }

    private <T> T get(String path, Map<String, String> variables, String authorization, Class<T> type) {
        return find(path, variables, authorization, type)
                .orElseThrow(
                        () -> new RoomMembershipUnavailableException("discord answered unknown member for " + path));
    }

    /** 404에 코드 10007("Unknown member")만 "없다"로 읽어 비운다. 그 밖의 실패는 전부 답하지 못한 것이다. */
    private <T> Optional<T> find(String path, Map<String, String> variables, String authorization, Class<T> type) {
        T body;
        try {
            body = restClient
                    .get()
                    .uri(apiUrl + path, variables)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(type);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) && isUnknownMember(e)) {
                return Optional.empty();
            }
            log.warn(
                    "discord membership endpoint answered {}", e.getStatusCode().value());
            throw new RoomMembershipUnavailableException(
                    "discord membership endpoint answered " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new RoomMembershipUnavailableException("discord membership endpoint could not be reached", e);
        }
        if (body == null) {
            throw new RoomMembershipUnavailableException("discord membership endpoint answered with no body");
        }
        return Optional.of(body);
    }

    private static boolean isUnknownMember(RestClientResponseException e) {
        try {
            ErrorBody error = e.getResponseBodyAs(ErrorBody.class);
            return error != null && error.code() != null && error.code() == UNKNOWN_MEMBER;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }
}
