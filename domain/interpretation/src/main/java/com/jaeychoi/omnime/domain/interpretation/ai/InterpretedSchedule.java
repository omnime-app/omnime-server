package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/**
 * AI 응답 JSON의 모양. 신뢰도는 일정이 아니라 해석 자체의 속성이라 여기서 초안과 분리한다.
 *
 * <p>{@code action}과 {@code recurrence}를 열거형이 아니라 문자열로 받는다. 모델이 열거된 값 밖의
 * 무언가를 돌려주면 Jackson이 역직렬화에서 죽는데, 조치나 반복 여부 하나 때문에 제목·시각까지 멀쩡한
 * 해석을 통째로 버릴 이유가 없다. 값 판정은 {@link ProposalType#of(String)}와
 * {@link DraftRecurrence#of(String)}가 하고, 모르는 값은 각각 생성과 반복 없음이 된다.
 */
record InterpretedSchedule(
        String action,
        String title,
        OffsetDateTime startAt,
        /**
         * <b>변경이 옮겨 갈 날짜.</b> 날짜만 있고 시각이 없다는 것이 타입에 드러나야 해서
         * {@link LocalDate}다.
         *
         * <p>"9월 13일로 옮겨"에는 날짜만 있다. 시각은 기존 일정의 것이고 모델은 사용자 달력을 보지
         * 못해 알 길이 없다 — {@code startAt}에 억지로 채우게 하면 종일 00:00으로 뭉개지고, 못
         * 채우면 그 건이 통째로 버려진다(실제로 그렇게 끝난 입력이 넷 있었다). 비워 두는 쪽이 사실에
         * 맞다: 시각은 대상 일정이 알고 있다.
         *
         * <p>{@code startAt}과 함께 오지 않는다. 둘 다 오면 더 구체적인 {@code startAt}이 이긴다.
         */
        LocalDate newDate,
        /**
         * 변경·취소가 가리키는 <b>기존 일정이 지금 잡혀 있는 시각</b>. 입력이 말해 줄 때만 찬다.
         *
         * <p>{@code startAt}과 갈라 두는 이유는 변경에 시각이 둘이기 때문이다 — 바뀌기 전과 뒤.
         * 하나로 두면 대상 찾기가 새 시각 근처를 뒤져서, 정작 그 일정이 있는 자리를 보지 않는다.
         */
        OffsetDateTime targetStartAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        String recurrence,
        OffsetDateTime recurrenceEndAt,
        double confidence) {

    /** 이 해석이 무엇을 하자는 것인지. 모델이 말하지 않았거나 모르는 값이면 생성이다. */
    ProposalType type() {
        return ProposalType.of(action);
    }

    ScheduleDraft toDraft() {
        return new ScheduleDraft(
                title,
                startAt,
                newDate,
                endAt,
                Boolean.TRUE.equals(allDay),
                location,
                description,
                null,
                DraftRecurrence.of(recurrence),
                recurrenceEndAt);
    }
}
