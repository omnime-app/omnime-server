package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;

/**
 * 모임 일정의 기록 — 일정의 모임 칸, 응답 줄({@code team_schedule_requests}), 회차별 빠짐({@code schedule_member_skips}),
 * 관심 없음({@code team_schedule_dismissals}).
 *
 * <p>응답 줄은 일정 행의 {@code @Version}을 건드리지 않는다 — 누가 답했다고 고치는 중인 사람이 충돌하면 안 된다(멤버 줄과 같다).
 */
public interface TeamScheduleRecords {

    /** 모임 일정이 하나도 없는 것으로 답한다. 모임 일정을 쓰지 않는 시험과 조립에 쓴다. */
    TeamScheduleRecords NONE = new TeamScheduleRecords() {
        @Override
        public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
            return Optional.empty();
        }

        @Override
        public Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds) {
            return Map.of();
        }

        @Override
        public void attach(ScheduleTeam team) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type) {
            return List.of();
        }

        @Override
        public List<ScheduleTeam> ofTeam(UUID teamId) {
            return List.of();
        }

        @Override
        public List<UUID> ofRoster(UUID rosterId) {
            return List.of();
        }

        @Override
        public List<ScheduleTeam> involving(UUID teamId, UUID userId) {
            return List.of();
        }

        @Override
        public List<UUID> deletedInvolving(UUID teamId, UUID userId) {
            return List.of();
        }

        @Override
        public List<ScheduleTeam> inCalendarOf(UUID userId, Collection<UUID> teamIds) {
            return List.of();
        }

        @Override
        public void hideTeam(UUID teamId, Instant at) {}

        @Override
        public void unhideTeam(UUID teamId) {}

        @Override
        public int deleteTeam(UUID teamId) {
            return 0;
        }

        @Override
        public Set<UUID> ownedOfTypes(UUID ownerId, Set<TeamCategoryType> types) {
            return Set.of();
        }

        @Override
        public List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId) {
            return List.of();
        }

        @Override
        public Map<UUID, List<TeamScheduleRequest>> requestsOf(Collection<UUID> scheduleIds, UUID userId) {
            return Map.of();
        }

        @Override
        public List<TeamScheduleRequest> requestsFor(UUID scheduleId) {
            return List.of();
        }

        @Override
        public Map<UUID, Integer> pendingApplicationCountsOf(Collection<UUID> scheduleIds) {
            return Map.of();
        }

        @Override
        public void save(TeamScheduleRequest request) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public void delete(TeamScheduleRequest request) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public Set<LocalDate> skipsOf(UUID scheduleId, UUID userId) {
            return Set.of();
        }

        @Override
        public void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public Map<UUID, Set<LocalDate>> skipsOf(Collection<UUID> scheduleIds, UUID userId) {
            return Map.of();
        }

        @Override
        public void clearSkips(UUID scheduleId, UUID userId) {}

        @Override
        public Map<UUID, Map<LocalDate, Set<UUID>>> skipsFor(Collection<UUID> scheduleIds) {
            return Map.of();
        }

        @Override
        public void splitOff(UUID fromScheduleId, UUID toScheduleId, LocalDate from) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public Set<UUID> dismissedOf(Collection<UUID> scheduleIds, UUID userId) {
            return Set.of();
        }

        @Override
        public void dismiss(UUID scheduleId, UUID userId, Instant at) {
            throw new UnsupportedOperationException("team schedules are not wired");
        }

        @Override
        public void undismiss(UUID scheduleId, UUID userId) {}

        @Override
        public void clearDismissals(UUID teamId, UUID userId) {}

        @Override
        public List<TeamScheduleRequest> pendingStartedBy(TeamRequestKind kind, Instant at, UUID after, int limit) {
            return List.of();
        }

        @Override
        public boolean expire(UUID requestId, Instant at) {
            return false;
        }
    };

    /** 모임 일정이면 그 모임 쪽 사실. 모임 일정이 아니거나 일정이 없으면 비어 있다. */
    Optional<ScheduleTeam> teamOf(UUID scheduleId);

    /** 그중 모임 일정인 것만 결과에 있다. */
    Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds);

    /**
     * 멤버 줄을 실제로 받는 자리로 — 모임 일정이면 참여자 편집 설정으로 깎는다({@link ScheduleTeam#participantRole}). 권한 판단을
     * 거치지 않고 멤버 줄을 바로 읽는 자리(목록의 공유 표시, 공유 화면의 사람, AI가 고칠 후보)가 쓴다. 조회 하나로 읽는다.
     */
    default List<ScheduleMember> grantedRoles(Collection<ScheduleMember> members) {
        if (members.isEmpty()) {
            return List.of();
        }
        Map<UUID, ScheduleTeam> teams =
                teamsOf(members.stream().map(ScheduleMember::scheduleId).collect(Collectors.toSet()));
        return members.stream()
                .map(member -> {
                    ScheduleTeam team = teams.get(member.scheduleId());
                    return team == null ? member : member.withRole(team.participantRole(member.role()));
                })
                .toList();
    }

    /**
     * 막 만든 일정을 모임 일정으로 만들거나 모임 칸을 바꾼다 — 모임·누구에게·신청 받기·성격·참여자 편집·근무표를 적는다. 일정 행의 {@code @Version}은
     * 건드리지 않는다. 숨김 칸은 여기서 적지 않는다.
     */
    void attach(ScheduleTeam team);

    /** 이 모임의 그 성격 일정 전부(숨긴 것 포함), 시작 차례. */
    List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type);

    /** 이 모임의 일정 전부(성격·숨김 무관, 근무 포함), 시작 차례. 앞으로 일정 찾기가 훑는다. */
    List<ScheduleTeam> ofTeam(UUID teamId);

    /** 이 근무표가 만든 근무(지우지 않은 것)의 일정 id. 근무표를 지울 때 함께 지운다. */
    List<UUID> ofRoster(UUID rosterId);

    /**
     * 이 모임의 일정 중 이 사람이 걸린 것(숨긴 것 포함) — 주인이거나, 멤버거나, 응답 줄이나 회차별 빠짐이 있다. 모임을 떠날 때 정리할
     * 일정이다.
     */
    List<ScheduleTeam> involving(UUID teamId, UUID userId);

    /**
     * 그 모임의 <b>지운</b> 일정 중 이 사람이 주인이 아니면서 걸린 것(멤버 줄·요청·빠짐). {@link #involving}은 지운 일정을 보지 않는다 —
     * 모임을 떠날 때 이것들도 떼어 내야 되살린 일정이 떠난 사람에게 보이지 않는다.
     */
    List<UUID> deletedInvolving(UUID teamId, UUID userId);

    /**
     * 이 모임들의 일정 중 이 사람의 캘린더에 든 것 — 주인이거나 멤버다(기념일 참여자 포함, {@link MyPlace#inCalendar}). 숨긴 것과
     * 근무표가 만든 근무는 빠진다(근무는 모임 상세의 "오늘 근무"가 따로 보인다). 조회 하나로 읽는다. 내 모임 목록이 모임마다 다음 일정과 기다리는 신청을 셀 때 쓴다.
     */
    List<ScheduleTeam> inCalendarOf(UUID userId, Collection<UUID> teamIds);

    /** 모임이 삭제 대기에 들어갔다 — 그 모임 일정을 모두에게서 숨긴다(이미 숨긴 것은 그대로). 일정 행의 {@code @Version}은 건드리지 않는다. */
    void hideTeam(UUID teamId, Instant at);

    /** 되살린 모임 — 그 모임 일정의 숨김을 푼다. */
    void unhideTeam(UUID teamId);

    /**
     * 완전 삭제 — 모임 행을 지우기 전에 그 모임 일정을 모두 지움 표시로 남긴다({@code TEAM_DELETED}, 되살리지 않는다). 멤버·응답·빠짐은
     * 일정 행에 걸려 남고 외부 캘린더 연결은 푼다. 새로 지운 수.
     */
    int deleteTeam(UUID teamId);

    /** 이 사람이 주인인 모임 일정 중 그 성격인 것(숨긴 것 제외)의 id. 밀린 일이 할 일 성격의 모임 일정을 고를 때 쓴다. */
    Set<UUID> ownedOfTypes(UUID ownerId, Set<TeamCategoryType> types);

    /** 이 사람의 이 일정 응답 줄 전부(갈래·상태 무관), 만든 차례. */
    List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId);

    /** 일정마다 이 사람의 응답 줄 전부, 만든 차례. 조회 하나로 읽는다. 줄이 없는 일정은 결과에 없다. */
    Map<UUID, List<TeamScheduleRequest>> requestsOf(Collection<UUID> scheduleIds, UUID userId);

    /** 이 일정의 응답 줄 전부(사람·갈래·상태 무관), 만든 차례 — 주인의 답 현황·기다리는 신청. */
    List<TeamScheduleRequest> requestsFor(UUID scheduleId);

    /** 일정마다 기다리는 참여 신청 수. 조회 하나로 센다. 없는 일정은 결과에 없다. */
    Map<UUID, Integer> pendingApplicationCountsOf(Collection<UUID> scheduleIds);

    /** 줄 하나를 적는다 — 같은 id가 있으면 그 줄의 상태·회차·답한 때를 바꾼다. */
    void save(TeamScheduleRequest request);

    /** 줄 하나를 지운다. 이미 없으면 아무 일도 없다. */
    void delete(TeamScheduleRequest request);

    /** 이 사람이 빠진 회차(원래 날짜). */
    Set<LocalDate> skipsOf(UUID scheduleId, UUID userId);

    /** 이 사람을 이 회차에서 뺀다. 이미 빠져 있으면 아무 일도 없다. */
    void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate);

    /** 이 사람의 회차별 빠짐을 모두 지운다 — 모임을 떠났거나 주인이 됐다. */
    void clearSkips(UUID scheduleId, UUID userId);

    /** 일정마다 이 사람이 빠진 회차. 조회 하나로 읽는다. 빠진 회차가 없는 일정은 결과에 없다. */
    Map<UUID, Set<LocalDate>> skipsOf(Collection<UUID> scheduleIds, UUID userId);

    /** 일정마다 회차별로 빠진 사람들. 조회 하나로 읽는다. 빠진 사람이 없는 일정은 결과에 없다. 함께하는 챌린지의 분모가 쓴다. */
    Map<UUID, Map<LocalDate, Set<UUID>>> skipsFor(Collection<UUID> scheduleIds);

    /**
     * 계열을 {@code from}에서 나눴다 — 뒷부분(새 일정)에 모임 칸(모임·누구에게·신청 받기·성격·숨김)을 옮겨 적고, 참여 요청·참여 신청
     * 줄을 같은 상태로 복사하고, 기다리는 계열 전체의 다시 묻기도 복사하고(두 부분 모두에 답할 것이 남는다 — 원래 일정에도 그대로),
     * 원래 날짜가 {@code from}이거나 뒤인 기다리는 회차 다시 묻기와 회차별 빠짐은 새 일정으로 옮긴다. 앞선 회차의 것은 원래 일정에
     * 남는다. 관심 없음은 두 부분 모두에 남긴다(시간이 바뀌어도 다시 띄우지 않는다). 한 트랜잭션이다.
     */
    void splitOff(UUID fromScheduleId, UUID toScheduleId, LocalDate from);

    /** 이 일정들 중 이 사람이 "관심 없음"으로 둔 것. 조회 하나로 읽는다. */
    Set<UUID> dismissedOf(Collection<UUID> scheduleIds, UUID userId);

    /** "관심 없음"으로 둔다. 이미 두었으면 아무 일도 없다 — 처음 둔 때 그대로다. */
    void dismiss(UUID scheduleId, UUID userId, Instant at);

    /** "관심 없음"을 푼다. 두지 않았으면 아무 일도 없다. */
    void undismiss(UUID scheduleId, UUID userId);

    /** 이 모임의 일정 전부(숨긴 것 포함)에서 이 사람의 "관심 없음"을 지운다 — 모임을 떠났다. */
    void clearDismissals(UUID teamId, UUID userId);

    /**
     * 그 갈래의 기다리는 줄 중 일정이 {@code at}까지 시작한 것({@code schedules.start_at <= at}), id 차례로 {@code after} 뒤부터
     * {@code limit}개. 정기 작업이 닫을 후보를 훑는다 — 닫을지는 회차를 펼쳐 본 쪽이 정한다.
     *
     * @param after 앞 쪽의 마지막 id. 처음이면 비어 있다
     */
    List<TeamScheduleRequest> pendingStartedBy(TeamRequestKind kind, Instant at, UUID after, int limit);

    /** 아직 기다리는 줄이면 답 없이 닫는다(EXPIRED, 답한 사람 없음). 그사이 누가 답했으면 아무 일도 없고 거짓이다. */
    boolean expire(UUID requestId, Instant at);
}
