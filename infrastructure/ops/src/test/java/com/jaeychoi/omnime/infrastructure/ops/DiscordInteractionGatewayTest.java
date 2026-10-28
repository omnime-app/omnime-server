package com.jaeychoi.omnime.infrastructure.ops;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.support.CaseDecision;
import com.jaeychoi.omnime.domain.support.ops.ButtonIds;
import com.jaeychoi.omnime.domain.support.ops.OpsInbound;

/** 버튼·창 요청을 읽고, 채널이 기대하는 응답 본문을 만든다. */
class DiscordInteractionGatewayTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");

    private final KeyPair keys = Ed25519SignaturesTest.generate();
    private final ObjectMapper json = new ObjectMapper();
    private final DiscordInteractionGateway gateway = new DiscordInteractionGateway(
            new Ed25519Signatures(Ed25519SignaturesTest.publicHex(keys), Clock.fixed(NOW, ZoneOffset.UTC)),
            RestClient.create("http://localhost:0"),
            json);

    @Test
    void readsAPingAButtonAndAModalSubmission() {
        UUID caseId = UUID.randomUUID();
        assertThat(parse("{\"type\":1}")).isInstanceOf(OpsInbound.Ping.class);

        OpsInbound button = parse(
                """
                {"type":3,"application_id":"app","token":"tok","member":{"user":{"id":"42"}},
                 "data":{"custom_id":"%s"}}"""
                        .formatted(ButtonIds.button(caseId, CaseDecision.DISMISS, 4)));
        assertThat(button)
                .isEqualTo(new OpsInbound.Pressed(
                        new ButtonIds.Pressed(caseId, CaseDecision.DISMISS, 4, false),
                        "42",
                        "app:tok",
                        Optional.empty()));

        OpsInbound modal = parse(
                """
                {"type":5,"application_id":"app","token":"tok","member":{"user":{"id":"42"}},
                 "data":{"custom_id":"%s","components":[{"type":1,"components":[{"type":4,"custom_id":"text","value":"고친 답"}]}]}}"""
                        .formatted(ButtonIds.modal(caseId, CaseDecision.REPLY, 4)));
        assertThat(((OpsInbound.Pressed) modal).text()).contains("고친 답");
    }

    @Test
    void readsAnAlertsInvestigateButtonWithTheMessageItSitsOn() {
        OpsInbound inbound = parse(
                """
                {"type":3,"application_id":"app","token":"tok","channel_id":"55","message":{"id":"66"},
                 "member":{"user":{"id":"42"}},"data":{"custom_id":"a:0123456789ab:1761641640:a1b2c3d4"}}""");

        assertThat(inbound).isInstanceOf(OpsInbound.AlertPressed.class);
        OpsInbound.AlertPressed alert = (OpsInbound.AlertPressed) inbound;
        assertThat(alert.messageRef()).isEqualTo("55:66");
        assertThat(alert.alert().requestId()).contains("a1b2c3d4");
    }

    @Test
    void ignoresButtonsItDidNotMakeAndUnknownKinds() {
        assertThat(parse("{\"type\":3,\"member\":{\"user\":{\"id\":\"42\"}},\"data\":{\"custom_id\":\"other\"}}"))
                .isInstanceOf(OpsInbound.Unknown.class);
        assertThat(parse("{\"type\":4}")).isInstanceOf(OpsInbound.Unknown.class);
    }

    @Test
    void writesTheResponsesTheChannelExpects() throws Exception {
        assertThat(json.readTree(gateway.pong()).path("type").asInt()).isEqualTo(1);
        assertThat(json.readTree(gateway.deferred()).path("data").path("flags").asInt())
                .isEqualTo(64);
        var modal = json.readTree(gateway.modal("m:x", "답변", "사용자에게 보낼 말", "가".repeat(5000)));
        assertThat(modal.path("type").asInt()).isEqualTo(9);
        assertThat(modal.path("data")
                        .path("components")
                        .get(0)
                        .path("components")
                        .get(0)
                        .path("value")
                        .asText())
                .hasSize(4000);
    }

    private OpsInbound parse(String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String timestamp = Long.toString(NOW.getEpochSecond());
        return gateway.parse(
                bytes,
                Map.of(
                        "X-Signature-Ed25519",
                        Ed25519SignaturesTest.sign(keys, timestamp, bytes),
                        "X-Signature-Timestamp",
                        timestamp));
    }
}
