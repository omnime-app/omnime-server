package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.AiRequest;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

class RecordingAiGatewayTest {

    private static final Instant NOW = Instant.parse("2026-09-28T01:00:00Z");
    private static final AiCaller CALLER = new AiCaller(UUID.randomUUID(), "schedule-changes-2026-09-24");
    private static final AiUsage USAGE = new AiUsage(1900, 120, 1024, 0, true, new BigDecimal("0.0009520"));
    private static final AiResponse ANSWER = new AiResponse("{\"events\":[]}", "openai/gpt-4.1-mini", USAGE);

    private final List<AiUsageEntry> ledger = new ArrayList<>();

    @Test
    void writesOneLinePerCallWithWhoseCallItWas() {
        RecordingAiGateway gateway = new RecordingAiGateway(request -> ANSWER, ledger::add, fixedClock());

        AiResponse response = gateway.generate(new AiRequest("system", "내일 3시 미팅", List.of(), CALLER));

        assertThat(response).isEqualTo(ANSWER);
        assertThat(ledger).containsExactly(new AiUsageEntry(CALLER, "openai/gpt-4.1-mini", USAGE, NOW));
    }

    /** 예산은 사람마다 센다. 주인 없는 줄은 어느 예산에도 넣을 수 없다. */
    @Test
    void leavesNoLineForACallThatBelongsToNobody() {
        RecordingAiGateway gateway = new RecordingAiGateway(request -> ANSWER, ledger::add, fixedClock());

        gateway.generate(new AiRequest("system", "내일 3시 미팅", List.of()));

        assertThat(ledger).isEmpty();
    }

    /** 돈은 이미 나갔다. 기록 한 줄 때문에 사용자가 기다린 답까지 버리지 않는다. */
    @Test
    void stillAnswersWhenTheLedgerFails() {
        RecordingAiGateway gateway = new RecordingAiGateway(
                request -> ANSWER,
                entry -> {
                    throw new IllegalStateException("ledger is down");
                },
                fixedClock());

        assertThat(gateway.generate(new AiRequest("system", "내일 3시 미팅", List.of(), CALLER)))
                .isEqualTo(ANSWER);
    }

    /** 실패한 호출은 답이 없다. 청구가 될지 모르는 것을 추측해 적지 않는다. */
    @Test
    void writesNothingWhenTheModelFails() {
        RecordingAiGateway gateway = new RecordingAiGateway(
                request -> {
                    throw new IllegalStateException("provider is down");
                },
                ledger::add,
                fixedClock());

        assertThatThrownBy(() -> gateway.generate(new AiRequest("system", "내일 3시 미팅", List.of(), CALLER)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ledger).isEmpty();
    }

    private static Clock fixedClock() {
        return Clock.fixed(NOW, ZoneOffset.UTC);
    }
}
