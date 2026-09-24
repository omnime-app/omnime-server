package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.LocalDate;
import java.util.UUID;

/**
 * 지울 일정의 사본을 뜨고, 그 사본으로 일정을 되살린다. 일정은 이 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p>되살린 일정은 <b>새 id</b>를 갖는다. 외부 캘린더로 내보낸 짝은 따라오지 않는다 — 앱의 동기화가 새 일정을 다시
 * 내보낸다.
 */
public interface CancelledScheduleArchive {

    /**
     * 지우기 직전의 사본. 없는 일정·남의 일정이면
     * {@link com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException}이다 — 지우기와
     * 같은 실패라 부르는 쪽이 그 대상 하나만 건너뛴다.
     */
    CancelledSchedule copyOf(UUID userId, UUID scheduleId);

    /**
     * "이번 회차만" 지울 때의 사본 — 그 회차의 예외가 지우기 전에 어땠는지(없음·옮김·이름·이미 지움). 되돌리면 그 모습으로
     * 돌려놓는다. 반복이 아닌 일정이면 계열 사본({@link #copyOf})과 같다. 기본 구현은 계열 사본이다(대역).
     */
    default CancelledSchedule copyOfOccurrence(UUID userId, UUID scheduleId, LocalDate occurrenceDate) {
        return copyOf(userId, scheduleId);
    }

    /**
     * 사본으로 되살리고 그 일정 id를 돌려준다. 계열 사본은 일정을 <b>새 id로</b> 만들고, 회차 사본은 그 계열(원래 id)의 회차
     * 예외를 사본대로 돌려놓는다.
     */
    UUID restore(UUID userId, CancelledSchedule cancelled);
}
