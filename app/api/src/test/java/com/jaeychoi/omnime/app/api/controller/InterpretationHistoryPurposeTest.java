package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationHistoryEntry;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;

/**
 * 기록은 <b>무엇을 부탁한 요청인지</b>를 함께 말해야 한다. 이 값이 없으면 메모를 나눠 달라고 부탁한
 * 줄에도 "일정을 찾았어요"가 뜨고, 여는 화면도 "찾은 일정"이라고 적는다 — 부탁한 것과 받은 것이
 * 어긋나면 사용자는 엉뚱한 것이 만들어진 줄 안다.
 */
class InterpretationHistoryPurposeTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-22T06:00:00Z");

    @Test
    void tellsThatTheRequestWasAskingToSplitANote() {
        InterpretationJob job = InterpretationJob.splitSteps(USER_ID, UUID.randomUUID(), "자료 모으고 초안 쓰기", NOW);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.SPLIT_STEPS);
    }

    /** 글·사진을 보낸 요청은 지금까지처럼 해석이다. */
    @Test
    void leavesAnOrdinaryRequestAsInterpretation() {
        InterpretationJob job =
                InterpretationJob.userSubmitted(USER_ID, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.INTERPRET);
    }

    private InterpretationHistoryResponse responseOf(InterpretationJob job) {
        return InterpretationHistoryResponse.from(new InterpretationHistoryEntry(job, 1, false), List.of());
    }
}
