package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.DeviceContext;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;

/** 도구가 보는 기기 문맥은 이 요청에서 기기 문맥을 실은 가장 늦은 말의 것이다 — 이어 보낸 말이 묶여도 지금 기기 상태를 읽는다. */
class AgentTurnDeviceTest {
    private static final Instant NOW = Instant.parse("2026-10-29T03:00:00Z");

    private static InterpretationMessage said(String text, int textStep) {
        return new InterpretationMessage(
                null,
                text,
                List.of(),
                List.of(),
                NOW,
                null,
                List.of(),
                Optional.of(DeviceContext.of(
                        new DeviceContext.Settings("standard", textStep, DayOfWeek.MONDAY, Set.of(), true, true))));
    }

    @Test
    void theLatestMessageWithADeviceContextIsTheTurnsDevice() {
        InterpretationJob job = InterpretationJob.userSubmitted(
                        UUID.randomUUID(), InterpretationEntryPoint.DIRECT, said("글자 크게", 2), false, false)
                .waiting()
                .gathering(said("아니 더 크게", 4))
                .gathering(InterpretationMessage.ofText("옛 앱에서 보낸 덧붙임", NOW));

        Optional<TurnDevice.Settings> device =
                AgentInterpretationTurns.deviceOf(job).flatMap(TurnDevice::settings);

        assertThat(device).map(TurnDevice.Settings::textStep).contains(4);
    }

    @Test
    void aRequestWithoutADeviceContextHasNone() {
        InterpretationJob job = InterpretationJob.userSubmitted(
                UUID.randomUUID(),
                InterpretationEntryPoint.DIRECT,
                InterpretationMessage.ofText("내일 3시 치과", NOW),
                false,
                false);

        assertThat(AgentInterpretationTurns.deviceOf(job)).isEmpty();
    }
}
