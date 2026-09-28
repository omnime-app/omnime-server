package com.jaeychoi.omnime.domain.interpretation.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;

/** 보낸 앱이 제목·종류 바꾸기를 그릴 줄 안다는 표시가 잡의 일생 내내 따라가는지. 다시 보내도, 보관함에서 풀어도 같은 앱이다. */
class InterpretationJobRenamesTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");

    @Test
    void anOldAppDoesNotAcceptRenames() {
        InterpretationJob job = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "입력", List.of(), List.of(), NOW),
                true,
                false);

        assertThat(job.acceptsStepEdits()).isTrue();
        assertThat(job.acceptsRenames()).isFalse();
    }

    @Test
    void theFlagSurvivesARetryAndAHold() {
        InterpretationJob job = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "입력", List.of(), List.of(), NOW),
                false,
                true);

        assertThat(InterpretationJob.retryOf(job, "다시", NOW).acceptsRenames()).isTrue();
        assertThat(job.held().resumed(NOW).acceptsRenames()).isTrue();
    }

    @Test
    void aMessengerMessageNeverAcceptsRenames() {
        assertThat(InterpretationJob.fromReceivedMessage(USER_ID, "slack", "입력", UUID.randomUUID(), NOW)
                        .acceptsRenames())
                .isFalse();
    }
}
