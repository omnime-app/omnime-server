package com.jaeychoi.omnime.domain.roster;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * 근무표 저장소. 지운 근무표(소프트 삭제)는 어디에서도 보이지 않는다.
 *
 * <p>바꾸는 일은 {@link #locked}로만 한다 — 근무표 행을 잠그고 그 안에서 세고 쓴다. 멤버 상한을 세는 것과 멤버를 넣는 것이 한
 * 트랜잭션이어야 동시에 넣은 두 사람이 한도를 넘지 않는다.
 */
public interface Rosters {

    /** 근무표와 처음 멤버·특정 날 인원을 한 트랜잭션에 넣는다. */
    void insert(Roster roster, List<RosterMember> members, List<DayDemand> dayDemands);

    Optional<Roster> find(UUID rosterId);

    /** 모임의 근무표, 기간이 늦은 것부터. */
    List<RosterSummary> listByTeam(UUID teamId);

    /** 근무표 전체 — 다듬기 revision의 배정까지. */
    Optional<RosterSnapshot> snapshot(UUID rosterId);

    /** 근무표 전체 — 게시된 revision의 배정으로. 게시된 적이 없으면 배정이 비어 있다. */
    Optional<RosterSnapshot> publishedSnapshot(UUID rosterId);

    /**
     * 근무 일정마다 그 근무 — 근무표가 가진 근무 시간대·포지션. 일정 응답의 근무 표시가 읽는다. 일정은 그것을 이은 가장 최근 게시 revision의
     * 칸으로 본다. 지운 근무표의 일정은 결과에 없다.
     */
    Map<UUID, ScheduledShift> shiftsOfSchedules(Collection<UUID> scheduleIds);

    /** 근무표 행을 잠그고 한 트랜잭션에서 일한다. 근무표가 없으면(지웠으면) 비어 있다. */
    <T> Optional<T> locked(UUID rosterId, Function<LockedRoster, T> work);
}
