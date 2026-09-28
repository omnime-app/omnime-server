package com.jaeychoi.omnime.app.api.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.ai.WrittenNote;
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

    @Test
    void tellsThatTheRequestWasAskingToAnalyzeASchedule() {
        InterpretationJob job = InterpretationJob.analysis(USER_ID, UUID.randomUUID(), "A사 견적", NOW);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
    }

    /** 글·사진을 보낸 요청은 지금까지처럼 해석이다. */
    @Test
    void leavesAnOrdinaryRequestAsInterpretation() {
        InterpretationJob job =
                InterpretationJob.userSubmitted(USER_ID, InterpretationEntryPoint.DIRECT, "내일 3시에 회의", List.of(), NOW);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.INTERPRET);
    }

    /** 함께 보낸 메모는 기록에도 실린다 — "메모 2개"와 그 글. 직접 적은 글은 따로다. 메모 없는 요청은 빈 배열이다. */
    @Test
    void carriesTheMemosSentWithTheRequest() {
        Instant writtenAt = Instant.parse("2026-09-20T04:05:00Z");
        InterpretationJob job = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                "3시에",
                List.of(),
                List.of(new WrittenNote("내일 민지랑 저녁", writtenAt)),
                NOW,
                false,
                false);

        InterpretationHistoryResponse response = responseOf(job);

        assertThat(response.inputText()).isEqualTo("3시에");
        assertThat(response.memos()).containsExactly(new InterpretationMemoResponse("내일 민지랑 저녁", writtenAt));
        assertThat(responseOf(InterpretationJob.userSubmitted(
                                USER_ID, InterpretationEntryPoint.DIRECT, "회의", List.of(), NOW))
                        .memos())
                .isEmpty();
    }

    private InterpretationHistoryResponse responseOf(InterpretationJob job) {
        return InterpretationHistoryResponse.from(new InterpretationHistoryEntry(job, 1, false), List.of());
    }
}
