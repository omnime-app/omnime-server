package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 함께하는 챌린지의 재료 — 사람마다의 체크와, 함께하는 사람이 체크할 수 있던 기간.
 *
 * <p>기간은 멤버 행을 바꾸는 저장소가 같은 트랜잭션에서 적는다(들어오기·권한 바꾸기·나가기·빼기·공유 멈추기·탈퇴). 여기서는
 * 읽기만 한다 — 적는 곳이 둘이면 언젠가 한쪽이 빠진다.
 */
public interface TogetherLedger {

    /** 이미 있으면 아무 일도 없다. */
    void check(UUID scheduleId, LocalDate occurredOn, UUID userId, Instant at);

    /** 없어도 실패가 아니다. */
    void uncheck(UUID scheduleId, LocalDate occurredOn, UUID userId);

    /** 일정마다, 회차(원래 날짜)마다 체크한 사람을 체크한 순으로. 한 번에 읽는다. */
    Map<UUID, Map<LocalDate, List<UUID>>> checksIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to);

    /** 지금 체크할 수 있는 사람이 함께하는 일정과 그 소유자. 저녁 알림이 살필 곳이다. */
    Map<UUID, UUID> ownersOfSchedulesWithOpenPeriods();

    /** 일정마다 체크할 수 있던 기간. 공유한 사람은 적지 않는다. 한 번도 함께한 사람이 없던 일정은 결과에 없다. */
    Map<UUID, List<CheckPeriod>> periodsOf(Collection<UUID> scheduleIds);
}
