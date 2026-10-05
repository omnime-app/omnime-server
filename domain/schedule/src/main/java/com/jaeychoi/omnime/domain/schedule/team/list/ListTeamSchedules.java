package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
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
import com.jaeychoi.omnime.support.common.CursorPage;

import lombok.RequiredArgsConstructor;

/**
 * 모임 화면의 일정 칸({@code GET /v1/teams/{teamId}/schedules}). 이 사람에게 보이는 것만, 줄마다 내 자리·인원·(주인에게) 기다리는
 * 신청 수를 싣는다. 끝난 모임도 볼 수 있고, 삭제 대기 모임은 모임장에게 빈 칸이고 멤버에게는 404다(모임이 그렇게 보인다).
 *
 * <p>한 페이지에 조회가 고정이다 — id 고르기, 일정 내용, 모임 칸, 내 응답 줄, 사람 수, 내 멤버 줄, (주인 줄이 있으면) 신청 수,
 * (주인도 멤버도 아닌 줄이 있으면) 관심 없음, 닉네임.
 */
@RequiredArgsConstructor
public class ListTeamSchedules {

    public static final int MAX_LIMIT = 50;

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
    public CursorPage<TeamScheduleRow> list(
            UUID userId, UUID teamId, TeamScheduleScope scope, String cursor, int limit) {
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
            return new CursorPage<>(List.of(), null, false);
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
        List<TeamScheduleRow> rows = rowsOf(userId, ordered);
        String next = null;
        if (hasNext && !ordered.isEmpty()) {
            Schedule last = ordered.getLast();
            next = new ScheduleCursor(anchor, last.startAt(), last.id()).encode();
        }
        return new CursorPage<>(rows, next, hasNext);
    }

    /**
     * 일정들을 이 사람의 줄로. 보이지 않는 일정은 빠진다. 막 만든 일정의 응답도 이것으로 그린다.
     */
    public List<TeamScheduleRow> rowsOf(UUID userId, List<Schedule> ordered) {
        if (ordered.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = ordered.stream().map(Schedule::id).collect(Collectors.toSet());
        Map<UUID, ScheduleTeam> found = records.teamsOf(ids);
        Map<UUID, List<TeamScheduleRequest>> mine = records.requestsOf(found.keySet(), userId);
        Map<UUID, Integer> counts = members.countsOf(ids);
        Set<UUID> joined = members.joinedBy(userId).stream()
                .map(ScheduleMember::scheduleId)
                .filter(ids::contains)
                .collect(Collectors.toSet());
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
        Map<UUID, String> names = members.nicknamesOf(
                ordered.stream().map(Schedule::userId).distinct().toList());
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
                                    place == MyPlace.CAN_APPLY && dismissed.contains(schedule.id())))
                            .stream();
                })
                .toList();
    }

    private Map<UUID, Optional<TeamMemberRole>> rolesOf(UUID userId, Collection<ScheduleTeam> found) {
        Map<UUID, Optional<TeamMemberRole>> roles = new HashMap<>();
        found.forEach(team -> roles.computeIfAbsent(team.teamId(), teamId -> teams.roleOf(teamId, userId)));
        return roles;
    }
}
