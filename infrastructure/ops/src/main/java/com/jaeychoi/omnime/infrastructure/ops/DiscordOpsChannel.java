package com.jaeychoi.omnime.infrastructure.ops;

import java.util.Optional;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.support.CaseKind;
import com.jaeychoi.omnime.domain.support.ops.OpsCaseView;
import com.jaeychoi.omnime.domain.support.ops.OpsChannel;

import lombok.extern.slf4j.Slf4j;

/**
 * 운영 봇으로 문의·신고 방에 메시지를 올리고 고친다. 메시지 자리는 {@code 방:메시지}다. 실패는 {@code WARN}으로만 남긴다 — {@code ERROR}는
 * 서버 에러 알림으로 같은 채널에 가는데, 채널이 죽었을 때 그 알림도 같이 실패하며 고리가 된다.
 */
@Slf4j
final class DiscordOpsChannel implements OpsChannel {

    private final RestClient api;
    private final OpsProperties properties;

    DiscordOpsChannel(RestClient api, OpsProperties properties) {
        this.api = api;
        this.properties = properties;
    }

    @Override
    public Optional<String> post(CaseKind kind, OpsCaseView view) {
        String channel = kind == CaseKind.INQUIRY ? properties.inquiryChannelId() : properties.reportChannelId();
        try {
            JsonNode created = api.post()
                    .uri("/channels/{channel}/messages", channel)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(DiscordMessages.of(view))
                    .retrieve()
                    .body(JsonNode.class);
            String id = created == null ? null : created.path("id").asText(null);
            return id == null ? Optional.empty() : Optional.of(channel + ":" + id);
        } catch (RestClientException failed) {
            log.warn("ops post failed: {}", failed.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void update(String messageRef, OpsCaseView view) {
        int split = messageRef.indexOf(':');
        if (split <= 0) {
            return;
        }
        try {
            api.patch()
                    .uri(
                            "/channels/{channel}/messages/{message}",
                            messageRef.substring(0, split),
                            messageRef.substring(split + 1))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(DiscordMessages.of(view))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException failed) {
            log.warn("ops update failed: {}", failed.getClass().getSimpleName());
        }
    }
}
