package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.NoScheduleFoundException;

/**
 * 이어 찾기가 돌 때 앞 요청이 없으면 모델을 부르지 않고 빈손({@code PHOTO_UNAVAILABLE})이다(2026-11-02 점검) — 기준 없이 사진을 읽으면 앞 턴이
 * 만든 카드를 처음부터 또 만들고, 사슬 가운데가 빠지면 맨 앞의 말을 잃는다. 받은 뒤 실행 사이에 앞 요청이 지워진 때(잡을 읽은 뒤 링크가 비기 전)를
 * 그대로 만든다. 모델·사진 풀이는 닿기 전에 끝나므로 넣지 않는다.
 */
class ContinuationPreviousGoneTest {
    private static final Instant NOW = Instant.parse("2026-11-02T01:00:00Z");
    private static final Instant CURSOR = Instant.parse("2026-12-15T01:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final AgentInterpretationTurns turns =
            new AgentInterpretationTurns(null, null, userId -> ZoneId.of("Asia/Seoul"), null, null, null, null, jobs);
    private final UUID alice = UUID.randomUUID();

    @Test
    void aContinuationWhosePreviousRequestIsGoneEndsWithoutCallingTheModel() {
        InterpretationJob first = photoRequest();
        InterpretationJob continuation = continuing(first);

        assertThat(reasonOf(continuation)).isEqualTo(InterpretationFailureReason.PHOTO_UNAVAILABLE);
    }

    @Test
    void aContinuationWhosePreviousRequestHasNoCursorEndsWithoutCallingTheModel() {
        InterpretationJob first = jobs.save(photoRequest());
        InterpretationJob continuation = continuing(first);

        assertThat(reasonOf(continuation)).isEqualTo(InterpretationFailureReason.PHOTO_UNAVAILABLE);
    }

    @Test
    void aChainMissingItsMiddleRequestEndsInsteadOfLosingTheFirstInstruction() {
        InterpretationJob first = photoRequest();
        InterpretationJob second = jobs.save(continuing(first));
        jobs.claim(second.id(), NOW);
        jobs.recordContinueAfter(second.id(), CURSOR);
        InterpretationJob previous = jobs.findByIdAndUserId(second.id(), alice).orElseThrow();
        assertThat(previous.continueAfter()).isEqualTo(CURSOR);
        InterpretationJob third = continuing(previous);

        assertThat(reasonOf(third)).isEqualTo(InterpretationFailureReason.PHOTO_UNAVAILABLE);
    }

    private InterpretationFailureReason reasonOf(InterpretationJob job) {
        return catchThrowableOfType(() -> turns.answer(job), NoScheduleFoundException.class)
                .reason();
    }

    private InterpretationJob photoRequest() {
        return InterpretationJob.userSubmitted(
                alice,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        UUID.randomUUID(),
                        "사진 속 학원 일정 다 넣어 줘",
                        List.of("interpretations/" + alice + "/a.jpg"),
                        List.of(),
                        NOW,
                        null),
                false,
                false);
    }

    private static InterpretationJob continuing(InterpretationJob previous) {
        return InterpretationJob.continuing(previous, UUID.randomUUID(), Optional.empty(), NOW, false, false);
    }
}
