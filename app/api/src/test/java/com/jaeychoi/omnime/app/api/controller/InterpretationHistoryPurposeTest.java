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
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;

/**
 * 기록은 <b>무엇을 부탁한 요청인지</b>를 함께 말해야 한다. 이 값이 없으면 일정을 분석해 달라고 부탁한
 * 줄에도 "일정을 찾았어요"가 뜨고, 여는 화면도 "찾은 일정"이라고 적는다 — 부탁한 것과 받은 것이
 * 어긋나면 사용자는 엉뚱한 것이 만들어진 줄 안다.
 */
class InterpretationHistoryPurposeTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-22T06:00:00Z");

    @Test
    void tellsThatTheRequestWasAskingToAnalyzeASchedule() {
        InterpretationJob job = InterpretationJob.analysis(USER_ID, UUID.randomUUID(), "A사 견적", NOW);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.ANALYZE);
    }

    /** 글·사진을 보낸 요청은 지금까지처럼 해석이다. */
    @Test
    void leavesAnOrdinaryRequestAsInterpretation() {
        InterpretationJob job = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "내일 3시에 회의", List.of(), List.of(), NOW, null),
                false,
                false);

        assertThat(responseOf(job).purpose()).isEqualTo(InterpretationPurpose.INTERPRET);
    }

    /** 함께 보낸 메모는 그 말에 실린다 — "메모 2개"와 그 글. 직접 적은 글은 따로다. 메모 없는 말은 빈 배열이다. */
    @Test
    void carriesTheMemosSentWithEachMessage() {
        Instant writtenAt = Instant.parse("2026-09-20T04:05:00Z");
        UUID clientMessageId = UUID.randomUUID();
        InterpretationJob job = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(
                        clientMessageId,
                        "3시에",
                        List.of("me/a.png"),
                        List.of(new WrittenNote("내일 민지랑 저녁", writtenAt)),
                        NOW,
                        null),
                false,
                false);

        InterpretationHistoryResponse response = responseOf(job);

        assertThat(response.messages())
                .containsExactly(new InterpretationMessageResponse(
                        clientMessageId,
                        "3시에",
                        1,
                        List.of(new InterpretationMemoResponse("내일 민지랑 저녁", writtenAt)),
                        List.of(),
                        NOW));
        assertThat(response.hint()).isNull();
        assertThat(responseOf(InterpretationJob.userSubmitted(
                                USER_ID,
                                InterpretationEntryPoint.DIRECT,
                                new InterpretationMessage(null, "회의", List.of(), List.of(), NOW, null),
                                false,
                                false))
                        .messages()
                        .getFirst()
                        .memos())
                .isEmpty();
    }

    /**
     * 다시 보낸 요청은 원본의 말 뒤에 덧붙인 한 줄이 새 말로 붙는다. 기록은 그 한 줄을 표식 없이 {@code hint}로 주고, 그 말의
     * 글은 비운다 — 표식은 모델에게 하는 말이지 사용자가 적은 글이 아니다.
     */
    @Test
    void showsARetryAsTheOriginalMessagesFollowedByTheHint() {
        InterpretationJob original = InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "회식하자", List.of(), List.of(), NOW, null),
                false,
                false);
        Instant later = NOW.plusSeconds(3_600);

        InterpretationHistoryResponse response = responseOf(InterpretationJob.retryOf(original, "다음 주 금요일 7시야", later));

        assertThat(response.messages())
                .extracting(InterpretationMessageResponse::text, InterpretationMessageResponse::sentAt)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("회식하자", NOW),
                        org.assertj.core.groups.Tuple.tuple(null, later));
        assertThat(response.hint()).isEqualTo("다음 주 금요일 7시야");
    }

    /** 보관함도 같은 말 목록을 준다. 사진은 말마다 개수만이다. */
    @Test
    void showsAHeldRequestAsItsMessages() {
        InterpretationJob held = InterpretationJob.userSubmitted(
                        USER_ID,
                        InterpretationEntryPoint.SHARE,
                        new InterpretationMessage(null, "이 시간표", List.of("me/a.png", "me/b.png"), List.of(), NOW, null),
                        false,
                        false)
                .held();

        InterpretationController.HeldInterpretationResponse response =
                InterpretationController.HeldInterpretationResponse.from(held, java.util.Map.of());

        assertThat(response.source()).isEqualTo(held.inputSource());
        assertThat(response.messages())
                .containsExactly(new InterpretationMessageResponse(null, "이 시간표", 2, List.of(), List.of(), NOW));
        assertThat(response.analysis()).as("분석이 아닌 요청").isNull();
    }

    /** 붙잡아 둔 "AI 분석"은 대상 일정을 함께 준다 — 앱이 메모 글 대신 "‘제목’ 분석"을 그린다. 볼 수 없으면 id만이다. */
    @Test
    void aHeldAnalysisCarriesItsSchedule() {
        java.util.UUID schedule = java.util.UUID.randomUUID();
        InterpretationJob held =
                InterpretationJob.analysis(USER_ID, schedule, "보험증 챙기기", NOW).held();

        InterpretationController.HeldInterpretationResponse response =
                InterpretationController.HeldInterpretationResponse.from(held, java.util.Map.of());

        assertThat(response.analysis().scheduleId()).isEqualTo(schedule);
        assertThat(response.analysis().title()).as("지금 볼 수 없는 일정").isNull();
    }

    private InterpretationHistoryResponse responseOf(InterpretationJob job) {
        return InterpretationHistoryResponse.from(new InterpretationHistoryEntry(job, 1, false), List.of());
    }
}
