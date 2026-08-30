package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/**
 * AI 응답 JSON의 모양. 신뢰도는 일정이 아니라 해석 자체의 속성이라 여기서 초안과 분리한다.
 *
 * <p>{@code recurrence}를 열거형이 아니라 문자열로 받는다. 모델이 다섯 값 밖의 무언가를 돌려주면
 * Jackson이 역직렬화에서 죽는데, 반복 여부 하나 때문에 제목·시각까지 멀쩡한 해석을 통째로 버릴 이유가
 * 없다. 값 판정은 {@link DraftRecurrence#of(String)}가 하고 모르는 값은 반복 없음이 된다.
 */
record InterpretedSchedule(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        String recurrence,
        OffsetDateTime recurrenceEndAt,
        double confidence) {

    ScheduleDraft toDraft() {
        return new ScheduleDraft(
                title,
                startAt,
                endAt,
                Boolean.TRUE.equals(allDay),
                location,
                description,
                null,
                DraftRecurrence.of(recurrence),
                recurrenceEndAt);
    }
}
