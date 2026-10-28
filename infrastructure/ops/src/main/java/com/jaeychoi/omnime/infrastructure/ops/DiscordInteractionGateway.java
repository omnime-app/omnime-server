package com.jaeychoi.omnime.infrastructure.ops;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.support.ops.ButtonIds;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;
import com.jaeychoi.omnime.domain.support.ops.OpsInteractionGateway;
import com.jaeychoi.omnime.domain.support.ops.OpsSignatureException;

import lombok.extern.slf4j.Slf4j;

/**
 * Discord 상호작용(버튼·창) 어댑터. 요청 종류는 PING(1)·버튼(3)·창 제출(5)만 다룬다. 응답은 PONG(1), 누른 사람에게만 보이는 "처리 중"(5,
 * 숨김 깃발 64), 창(9), 누른 사람에게만 보이는 한 줄(4)이다. 뒤늦은 한 줄은 상호작용 토큰으로 "처리 중" 응답을 고친다 — 토큰은 잠깐만 쓰이고
 * 저장하지 않는다.
 */
@Slf4j
final class DiscordInteractionGateway implements OpsInteractionGateway {

    private static final int EPHEMERAL = 64;
    private static final int MAX_TITLE = 45;
    private static final int MAX_TEXT = 4000;

    private final Ed25519Signatures signatures;
    private final RestClient api;
    private final ObjectMapper json;

    DiscordInteractionGateway(Ed25519Signatures signatures, RestClient api, ObjectMapper json) {
        this.signatures = signatures;
        this.api = api;
        this.json = json;
    }

    @Override
    public OpsInbound parse(byte[] body, Map<String, String> headers) {
        signatures.verify(header(headers, "x-signature-ed25519"), header(headers, "x-signature-timestamp"), body);
        JsonNode root;
        try {
            root = json.readTree(body);
        } catch (java.io.IOException malformed) {
            throw new OpsSignatureException("ops request body is not JSON");
        }
        int type = root.path("type").asInt();
        if (type == 1) {
            return new OpsInbound.Ping();
        }
        if (type != 3 && type != 5) {
            return new OpsInbound.Unknown();
        }
        String customId = root.path("data").path("custom_id").asText(null);
        String user = root.path("member")
                .path("user")
                .path("id")
                .asText(root.path("user").path("id").asText(""));
        Optional<ButtonIds.AlertButton> alert = type == 3 ? ButtonIds.parseAlert(customId) : Optional.empty();
        if (alert.isPresent() && !user.isBlank()) {
            String messageRef = root.path("channel_id").asText() + ":"
                    + root.path("message").path("id").asText();
            return new OpsInbound.AlertPressed(
                    alert.get(),
                    user,
                    root.path("application_id").asText() + ":"
                            + root.path("token").asText(),
                    messageRef);
        }
        Optional<ButtonIds.Pressed> pressed = ButtonIds.parse(customId);
        if (pressed.isEmpty() || user.isBlank()) {
            return new OpsInbound.Unknown();
        }
        String replyRef =
                root.path("application_id").asText() + ":" + root.path("token").asText();
        return new OpsInbound.Pressed(pressed.get(), user, replyRef, type == 5 ? modalText(root) : Optional.empty());
    }

    private static Optional<String> modalText(JsonNode root) {
        for (JsonNode row : root.path("data").path("components")) {
            for (JsonNode component : row.path("components")) {
                if ("text".equals(component.path("custom_id").asText())) {
                    return Optional.ofNullable(component.path("value").asText(null));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public String pong() {
        return write(Map.of("type", 1));
    }

    @Override
    public String deferred() {
        return write(Map.of("type", 5, "data", Map.of("flags", EPHEMERAL)));
    }

    @Override
    public String notice(String text) {
        return write(Map.of("type", 4, "data", Map.of("content", text, "flags", EPHEMERAL)));
    }

    @Override
    public String modal(String id, String title, String label, String prefill) {
        Map<String, Object> input = Map.of(
                "type",
                4,
                "custom_id",
                "text",
                "style",
                2,
                "label",
                clip(label, MAX_TITLE),
                "value",
                clip(prefill, MAX_TEXT),
                "max_length",
                MAX_TEXT,
                "required",
                true);
        return write(Map.of(
                "type",
                9,
                "data",
                Map.of(
                        "custom_id", id,
                        "title", clip(title, MAX_TITLE),
                        "components", List.of(Map.of("type", 1, "components", List.of(input))))));
    }

    @Override
    public void reply(String replyRef, String text) {
        int split = replyRef.indexOf(':');
        if (split <= 0) {
            return;
        }
        try {
            api.patch()
                    .uri(
                            "/webhooks/{app}/{token}/messages/@original",
                            replyRef.substring(0, split),
                            replyRef.substring(split + 1))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("content", text, "allowed_mentions", Map.of("parse", List.of())))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException failed) {
            // 토큰과 주소가 로그에 남지 않게 종류만 적는다.
            log.warn("ops reply failed: {}", failed.getClass().getSimpleName());
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String header(Map<String, String> headers, String name) {
        return headers.entrySet().stream()
                .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).equals(name))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private static String clip(String value, int max) {
        String safe = value == null ? "" : value;
        return safe.length() <= max ? safe : safe.substring(0, max);
    }
}
