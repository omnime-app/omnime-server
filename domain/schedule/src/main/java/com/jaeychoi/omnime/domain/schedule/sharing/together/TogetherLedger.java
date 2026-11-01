package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 완료 체크의 장부 — (일정, 회차, 사람)마다의 체크와, 함께하는 사람이 체크할 수 있던 기간. 혼자 하는 일정의 완료는 주인의 체크 한 줄이고,
 * 함께하는 챌린지는 사람마다 체크한다(재설계 PR-E — 완료 기록과 사람마다 체크가 한 표). "완료"를 읽는 길은 {@link CheckedCompletions}다.
 *
 * <p>기간은 멤버 행을 바꾸는 저장소가 같은 트랜잭션에서 적는다(들어오기·권한 바꾸기·나가기·빼기·공유 멈추기·탈퇴). 여기서는
 * 읽기만 한다 — 적는 곳이 둘이면 언젠가 한쪽이 빠진다.
 */
public interface TogetherLedger {

    /** 이미 있으면 아무 일도 없다. */
    void check(UUID scheduleId, LocalDate occurredOn, UUID userId, Instant at);

    /** 없어도 실패가 아니다. */
    void uncheck(UUID scheduleId, LocalDate occurredOn, UUID userId);

    /**
     * 혼자 하는 일정의 완료 — 그 일정 주인의 체크로 적는다(공유 할 일은 누가 눌러도 모두의 완료다). 이미 있으면 아무 일도 없다. 지운 일정·주인이
     * 없는 일정이면 적지 않는다.
     */
    void checkAsOwner(UUID scheduleId, LocalDate occurredOn, Instant at);

    /** 그 회차의 체크를 모두 지운다 — 혼자 하는 일정의 완료 풀기. 없어도 실패가 아니다. */
    void uncheckAll(UUID scheduleId, LocalDate occurredOn);

    /** 일정마다, 회차(원래 날짜)마다 체크한 사람을 체크한 순으로. 한 번에 읽는다. */
    Map<UUID, Map<LocalDate, List<UUID>>> checksIn(Collection<UUID> scheduleIds, LocalDate from, LocalDate to);

    /** {@link #checksIn}을 {@code from}(포함)부터 끝까지. {@code from}이 비어 있으면 처음부터다. */
    Map<UUID, Map<LocalDate, List<UUID>>> checksSince(Collection<UUID> scheduleIds, LocalDate from);

    /** 체크가 하나라도 있는 일정. */
    Set<UUID> checkedAmong(Collection<UUID> scheduleIds);

    /** 지금 체크할 수 있는 사람이 함께하는 일정과 그 소유자. 저녁 알림이 살필 곳이다. */
    Map<UUID, UUID> ownersOfSchedulesWithOpenPeriods();

    /** 일정마다 체크할 수 있던 기간. 공유한 사람은 적지 않는다. 한 번도 함께한 사람이 없던 일정은 결과에 없다. */
    Map<UUID, List<CheckPeriod>> periodsOf(Collection<UUID> scheduleIds);
}
