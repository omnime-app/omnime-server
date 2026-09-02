package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 대상 후보 조회의 프로젝션. 반복 여부를 <b>불리언이 아니라 원래 문자열로</b> 받는 이유는 JPQL 생성자
 * 표현식 안에서 {@code CASE ... THEN TRUE}를 쓰지 않기 위해서다 — 방언에 따라 흔들리는 자리를 굳이
 * 쿼리에 두지 않고, 값 하나 옮기는 일은 어댑터에서 한다.
 */
record ScheduleTargetRow(
        UUID id,
        String title,
        String description,
        OffsetDateTime startAt,
        String sourcePlatform,
        String sourceRoomId,
        String recurrenceRule) {

    boolean recurring() {
        return recurrenceRule != null && !"NONE".equals(recurrenceRule);
    }
}
