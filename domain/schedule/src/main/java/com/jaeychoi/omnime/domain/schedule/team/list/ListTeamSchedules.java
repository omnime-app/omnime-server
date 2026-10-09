package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;

import lombok.RequiredArgsConstructor;

/**
 * 모임 화면의 일정 칸({@code GET /v1/teams/{teamId}/schedules}). 이 사람에게 보이는 것만, 줄마다 내 자리·인원·(주인에게) 기다리는
 * 신청 수를 싣는다. 끝난 모임도 볼 수 있고, 삭제 대기 모임은 모임장에게 빈 칸이고 멤버에게는 404다(모임이 그렇게 보인다).
 *
 * <p>한 페이지에 조회가 고정이다 — id 고르기, 일정 내용, 모임 칸, 내 응답 줄, 사람 수, 먼저 들어온 멤버(미리보기), 내 멤버 줄,
 * (주인 줄이 있으면) 신청 수, (주인도 멤버도 아닌 줄이 있으면) 관심 없음, 닉네임. 관심 없는 일정 수는 따로 — 관심 없음으로 둔 예정
 * id, (있으면) 그 모임 칸과 내 응답 줄.
 */
@RequiredArgsConstructor
public class ListTeamSchedules {

    public static final int MAX_LIMIT = 50;

    /** 줄마다 싣는 함께하는 사람 미리보기의 최대 인원(주인 포함). */
    public static final int PREVIEW_SIZE = 3;

    private final TeamScheduleQueries queries;
    private final JoinedScheduleQueries schedules;
    private final TeamScheduleRecords records;
    private final ScheduleMembers members;
    private final TeamDirectory teams;
    private final Clock clock;

    /**
     * @throws TeamUnavailableException 멤버이 아니거나 보이지 않는 모임이다(404)
     * @throws InvalidScheduleLimitException 개수가 1~50 밖이다(400)
     * @throws com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleCursorException 커서가 틀렸다(400)
     */
    public TeamSchedulePage list(UUID userId, UUID teamId, TeamScheduleScope scope, String cursor, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidScheduleLimitException(limit);
        }
        TeamMemberRole role = teams.roleOf(teamId, userId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        TeamLifecycle status = teams.statusOf(teamId)
                .orElseThrow(() -> new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND));
        if (status == TeamLifecycle.PENDING_DELETE) {
            if (role != TeamMemberRole.OWNER) {
                throw new TeamUnavailableException(teamId, TeamUnavailableException.Reason.NOT_FOUND);
            }
            return new TeamSchedulePage(List.of(), null, false, 0);
        }
        ScheduleCursor after = cursor == null || cursor.isBlank() ? null : ScheduleCursor.decode(cursor);
        OffsetDateTime anchor =
                after == null ? OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC) : after.anchor();
        List<UUID> ids =
                queries.visibleIn(teamId, userId, role == TeamMemberRole.OWNER, scope, anchor, after, limit + 1);
        boolean hasNext = ids.size() > limit;
        List<UUID> page = hasNext ? ids.subList(0, limit) : ids;
        Map<UUID, Schedule> byId =
                schedules.findAllByIdIn(page).stream().collect(Collectors.toMap(Schedule::id, Function.identity()));
        List<Schedule> ordered =
                page.stream().map(byId::get).filter(found -> found != null).toList();
        Set<UUID> joined = joinedBy(userId);
        List<TeamScheduleRow> rows = rowsOf(userId, ordered, joined);
        String next = null;
        if (hasNext && !ordered.isEmpty()) {
            Schedule last = ordered.getLast();
            next = new ScheduleCursor(anchor, last.startAt(), last.id()).encode();
        }
        return new TeamSchedulePage(rows, next, hasNext, dismissedCount(userId, teamId, role, anchor, joined));
    }

    /**
     * 관심 없음으로 둔 예정 일정 중 지금 자리가 신청 가능인 것의 수({@link TeamSchedulePage#dismissedCount()}). 자리는 줄과 같은
     * {@link MyPlace#decide}로 정한다 — 그사이 멤버가 됐거나 신청했거나 신청을 닫은 일정은 세지 않는다.
     */
    private int dismissedCount(UUID userId, UUID teamId, TeamMemberRole role, OffsetDateTime anchor, Set<UUID> joined) {
        List<UUID> ids = queries.dismissedUpcomingIn(teamId, userId, anchor);
        if (ids.isEmpty()) {
            return 0;
        }
        Map<UUID, ScheduleTeam> found = records.teamsOf(ids);
        Map<UUID, List<TeamScheduleRequest>> mine = records.requestsOf(found.keySet(), userId);
        return (int) found.values().stream()
                .filter(team -> team.teamId().equals(teamId))
                .filter(team -> MyPlace.decide(
                                team.ownerId().equals(userId),
                                joined.contains(team.scheduleId()),
                                Optional.of(role),
                                team.acceptsApplications(),
                                mine.getOrDefault(team.scheduleId(), List.of()),
                                team.categoryType().includesWholeTeam())
                        .filter(MyPlace.CAN_APPLY::equals)
                        .isPresent())
                .count();
    }

    /**
     * 일정들을 이 사람의 줄로. 보이지 않는 일정은 빠진다. 막 만든 일정의 응답도 이것으로 그린다.
     */
    public List<TeamScheduleRow> rowsOf(UUID userId, List<Schedule> ordered) {
        return ordered.isEmpty() ? List.of() : rowsOf(userId, ordered, joinedBy(userId));
    }

    /** 이 사람이 멤버로 함께하는 일정의 id 전부(주인인 것 제외). */
    private Set<UUID> joinedBy(UUID userId) {
        return members.joinedBy(userId).stream().map(ScheduleMember::scheduleId).collect(Collectors.toSet());
    }

    private List<TeamScheduleRow> rowsOf(UUID userId, List<Schedule> ordered, Set<UUID> joinedAll) {
        if (ordered.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = ordered.stream().map(Schedule::id).collect(Collectors.toSet());
        Map<UUID, ScheduleTeam> found = records.teamsOf(ids);
        Map<UUID, List<TeamScheduleRequest>> mine = records.requestsOf(found.keySet(), userId);
        Map<UUID, Integer> counts = members.countsOf(ids);
        Map<UUID, List<UUID>> firstMembers = members.firstMemberIdsOf(ids, PREVIEW_SIZE - 1);
        Set<UUID> joined = joinedAll.stream().filter(ids::contains).collect(Collectors.toSet());
        Set<UUID> owned = ordered.stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .map(Schedule::id)
                .collect(Collectors.toSet());
        Map<UUID, Integer> pending = owned.isEmpty() ? Map.of() : records.pendingApplicationCountsOf(owned);
        Set<UUID> others = found.keySet().stream()
                .filter(id -> !owned.contains(id) && !joined.contains(id))
                .collect(Collectors.toSet());
        Set<UUID> dismissed = others.isEmpty() ? Set.of() : records.dismissedOf(others, userId);
        Map<UUID, Optional<TeamMemberRole>> roles = rolesOf(userId, found.values());
        Set<UUID> people = new HashSet<>();
        ordered.forEach(schedule -> people.add(schedule.userId()));
        firstMembers.values().forEach(people::addAll);
        Map<UUID, String> names = members.nicknamesOf(people);
        return ordered.stream()
                .filter(schedule -> found.containsKey(schedule.id()))
                .flatMap(schedule -> {
                    ScheduleTeam team = found.get(schedule.id());
                    boolean owner = owned.contains(schedule.id());
                    boolean member = !owner && joined.contains(schedule.id());
                    List<TeamScheduleRequest> requests = mine.getOrDefault(schedule.id(), List.of());
                    return MyPlace.decide(
                            owner,
                            member,
                            owner || member ? Optional.empty() : roles.get(team.teamId()),
                            team.acceptsApplications(),
                            requests,
                            team.categoryType().includesWholeTeam())
                            .map(place -> new TeamScheduleRow(
                                    schedule,
                                    place,
                                    team.categoryType(),
                                    1 + counts.getOrDefault(schedule.id(), 0),
                                    owner ? pending.getOrDefault(schedule.id(), 0) : null,
                                    Reconfirm.of(requests),
                                    names.get(schedule.userId()),
                                    team.handedOver(),
                                    team.participantsCanEdit(),
                                    place == MyPlace.CAN_APPLY && dismissed.contains(schedule.id()),
                                    previewOf(schedule, firstMembers, names)))
                            .stream();
                })
                .toList();
    }

    /** 주인이 먼저, 그다음 먼저 들어온 멤버 — 모두 {@link #PREVIEW_SIZE}명까지. */
    private static List<TeamSchedulePerson> previewOf(
            Schedule schedule, Map<UUID, List<UUID>> firstMembers, Map<UUID, String> names) {
        List<TeamSchedulePerson> preview = new ArrayList<>();
        preview.add(new TeamSchedulePerson(schedule.userId(), names.get(schedule.userId())));
        firstMembers.getOrDefault(schedule.id(), List.of()).stream()
                .filter(memberId -> !memberId.equals(schedule.userId()))
                .limit(PREVIEW_SIZE - 1)
                .forEach(memberId -> preview.add(new TeamSchedulePerson(memberId, names.get(memberId))));
        return preview;
    }

    private Map<UUID, Optional<TeamMemberRole>> rolesOf(UUID userId, Collection<ScheduleTeam> found) {
        Map<UUID, Optional<TeamMemberRole>> roles = new HashMap<>();
        found.forEach(team -> roles.computeIfAbsent(team.teamId(), teamId -> teams.roleOf(teamId, userId)));
        return roles;
    }
}
