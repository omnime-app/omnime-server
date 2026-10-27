package com.jaeychoi.omnime.domain.schedule.deletion;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 지운 일정(지움 표시가 있는 행). 읽기는 <b>되살릴 수 있는 것만</b>({@link ScheduleDeletedVia#restorable}), 그 사람이 소유자인 것만 —
 * 지운 일정은 소유자만 지울 수 있었으니 되살리기도 소유자만이다. 함께하던 사람·모임 멤버에게는 보이지 않는다.
 */
public interface DeletedSchedules {

    /** {@code since} 뒤에 지운 것을 최근에 지운 것부터 최대 {@code limit}개. */
    List<DeletedSchedule> recentOf(UUID ownerId, Instant since, int limit);

    Optional<DeletedSchedule> find(UUID ownerId, UUID scheduleId);

    /**
     * 지움 표시를 지운다 — 같은 id로, 딸린 것(멤버·공유 링크·모임 답·하위 작업…)과 함께 돌아온다. 되살렸거나 이미 살아 있으면 참,
     * 그 사람의 일정이 아니거나 되살릴 수 없게 지운 것이면 거짓이다. 함께하던 사람에게 알리지 않는다(기획 Q4).
     */
    boolean restore(UUID ownerId, UUID scheduleId);
}
