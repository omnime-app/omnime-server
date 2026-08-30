package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;

/**
 * AI 응답 JSON의 모양. 신뢰도는 일정이 아니라 해석 자체의 속성이라 여기서 초안과 분리한다.
 */
record InterpretedSchedule(
        String title,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        Boolean allDay,
        String location,
        String description,
        double confidence) {

    ScheduleDraft toDraft() {
        return new ScheduleDraft(title, startAt, endAt, Boolean.TRUE.equals(allDay), location, description, null);
    }
}
