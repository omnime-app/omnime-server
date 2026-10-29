package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 제안으로 고친 하위 작업을 되돌릴 기록. 고치기 직전의 목록은 제안의 {@code stepsBefore}에 있고, 여기는 <b>고친 직후의 모습</b>이다.
 *
 * <p>되돌리기는 지금 모습이 {@code afterState}와 같을 때만 한다(2026-10-29 결정) — 그 뒤에 누가 줄을 더하거나 체크했으면 되돌리기가 그것을
 * 지운다. {@code afterState}는 목록(줄·순서·해낸 여부)과 반복 일정이면 모든 회차의 체크를 뜬 지문이고 이 모듈은 읽지 않는다 — 뜨는 것도
 * 견주는 것도 {@link EditedSteps}를 채우는 쪽이다.
 *
 * @param scheduleId 고친 일정
 * @param occurrenceDate 반복 일정이면 체크를 적은 회차(원래 날짜). 되돌릴 때 고치기 전 체크를 그 회차에 적는다. 반복이 아니면 비어 있다
 * @param afterState 고친 직후의 지문
 */
public record StepsUndo(UUID scheduleId, LocalDate occurrenceDate, String afterState) {

    public StepsUndo {
        if (scheduleId == null || afterState == null || afterState.isBlank()) {
            throw new IllegalArgumentException("a steps undo needs the schedule and the state after the edit");
        }
    }
}
