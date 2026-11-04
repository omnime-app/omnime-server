package com.jaeychoi.omnime.domain.roster;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    /**
     * 같은 모임의 게시된 다른 근무표({@code rosterId} 빼고)에서 {@code from}~{@code to} 사이의 근무와 사람마다 덮인 날(근무표 경계).
     * 지금 근무할 멤버(떠나지 않은)의 칸만 센다. 사람은 회원 번호다 — 다른 근무표의 근무 멤버 번호는 이 근무표에서 뜻이 없다. 회원이 아닌
     * 멤버의 칸은 들지 않는다. 쓰는 쪽이 {@link PublishedNeighbours.Accounts#forMembers}로 이 근무표의 멤버로 옮긴다.
     */
    PublishedNeighbours.Accounts neighbours(UUID teamId, UUID rosterId, LocalDate from, LocalDate to);

    /** 이 모임의 근무표 중 이 회원이 지금 근무할 멤버(떠나지 않은)인 것. 모임 상세 카드가 끝난 근무표를 스냅샷 없이 셀 때 쓴다. */
    Set<UUID> rostersWithMember(UUID teamId, UUID userId);

    /** 근무표 행을 잠그고 한 트랜잭션에서 일한다. 근무표가 없으면(지웠으면) 비어 있다. */
    <T> Optional<T> locked(UUID rosterId, Function<LockedRoster, T> work);

    /**
     * {@link #locked}와 같되 남이 잡고 있으면 기다리지 않고 비어 있다({@code FOR UPDATE SKIP LOCKED}) — 정기 작업이 쓴다. 다음 회차가 다시
     * 본다.
     */
    <T> Optional<T> lockedIfFree(UUID rosterId, Function<LockedRoster, T> work);

    /** 신청 받는 중이고 마감 시각이 {@code now} 이전인 근무표, id 차례로 {@code after} 다음부터 {@code limit}개. */
    List<UUID> requestsClosingBy(Instant now, UUID after, int limit);

    /**
     * 신청 받는 중이고 마감 시각이 {@code dueAt} 이전인데 마감 하루 전 알림을 아직 보내지 않은 근무표, id 차례로. 마감이 이미 지난 것도
     * 들어 있다 — 잠근 뒤 다시 본다.
     */
    List<UUID> requestsDueBy(Instant dueAt, UUID after, int limit);
}
