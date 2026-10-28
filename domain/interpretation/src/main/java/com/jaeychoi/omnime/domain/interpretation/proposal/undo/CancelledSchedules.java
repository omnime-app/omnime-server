package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 제안으로 지울 일정을 되돌릴 수 있게 적어 두고, 되돌린다. 일정은 이 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p>일정째 지운 것은 지움 표시라 사본이 없다 — 되돌리면 <b>같은 id</b>로, 공유·모임·수정 기록이 붙은 채 돌아온다. "이번 회차만"
 * 지운 것은 그 회차의 예외가 어땠는지를 남긴다.
 */
public interface CancelledSchedules {

    /**
     * 일정째 지우기 직전의 기록(일정 id만). 없는 일정·남의 일정이면
     * {@link com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException}이다 — 지우기와
     * 같은 실패라 부르는 쪽이 그 대상 하나만 건너뛴다.
     */
    CancelledSchedule recordOf(UUID userId, UUID scheduleId);

    /**
     * "이번 회차만" 지울 때의 기록 — 그 회차의 예외가 지우기 전에 어땠는지(없음·옮김·이름·이미 지움). 되돌리면 그 모습으로
     * 돌려놓는다. 반복이 아닌 일정이면 일정째 기록({@link #recordOf})과 같다. 기본 구현은 일정째 기록이다(대역).
     */
    default CancelledSchedule recordOfOccurrence(UUID userId, UUID scheduleId, LocalDate occurrenceDate) {
        return recordOf(userId, scheduleId);
    }

    /**
     * 기록대로 되돌리고 그 일정 id를 돌려준다 — 언제나 원래 id다. 일정째 지운 것은 지움 표시를 지우고, 회차 기록은 그 계열의 회차
     * 예외를 기록대로 돌려놓는다. 되살릴 일정이 없으면(탈퇴로 진짜로 지워졌거나, 모임이 완전히 지워져 되살릴 수 없다) 실패다.
     */
    UUID restore(UUID userId, CancelledSchedule cancelled);
}
