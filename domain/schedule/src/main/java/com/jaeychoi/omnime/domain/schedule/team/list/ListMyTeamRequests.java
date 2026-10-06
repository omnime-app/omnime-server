package com.jaeychoi.omnime.domain.schedule.team.list;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 내가 답할 것({@code GET /v1/me/team-requests}) — 기다리는 참여 요청과 다시 묻기를 모든 모임에서 모은다. 함께 탭·예정 탭 띠의
 * 수가 이것이다. 진행 중인 모임이고 내가 아직 멤버인 것만 — 끝난 모임에서는 답할 수 없고 나간 모임의 요청은 남의 일이다. 일정이
 * 이른 차례(같으면 요청이 이른 차례)다.
 */
@RequiredArgsConstructor
public class ListMyTeamRequests {

    private final TeamScheduleQueries queries;
    private final JoinedScheduleQueries schedules;
    private final TeamScheduleRecords records;
    private final ScheduleMembers members;
    private final TeamDirectory teams;

    public List<MyTeamRequest> list(UUID userId) {
        List<TeamScheduleRequest> pending = queries.pendingAnswersOf(userId);
        if (pending.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = pending.stream().map(TeamScheduleRequest::scheduleId).collect(Collectors.toSet());
        Map<UUID, Schedule> byId =
                schedules.findAllByIdIn(ids).stream().collect(Collectors.toMap(Schedule::id, Function.identity()));
        Map<UUID, ScheduleTeam> found = records.teamsOf(ids);
        Map<UUID, Boolean> answerable = new HashMap<>();
        found.values()
                .forEach(team -> answerable.computeIfAbsent(
                        team.teamId(),
                        teamId -> teams.statusOf(teamId)
                                        .filter(TeamLifecycle.ACTIVE::equals)
                                        .isPresent()
                                && teams.roleOf(teamId, userId).isPresent()));
        Set<UUID> open = answerable.entrySet().stream()
                .filter(Map.Entry::getValue)
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
        Map<UUID, TeamCard> cards = open.isEmpty() ? Map.of() : teams.cardsOf(open);
        Map<UUID, String> names = members.nicknamesOf(
                byId.values().stream().map(Schedule::userId).distinct().toList());
        return pending.stream()
                .filter(request -> byId.containsKey(request.scheduleId())
                        && found.containsKey(request.scheduleId())
                        && open.contains(found.get(request.scheduleId()).teamId()))
                .map(request -> {
                    Schedule schedule = byId.get(request.scheduleId());
                    ScheduleTeam team = found.get(request.scheduleId());
                    TeamCard card = cards.getOrDefault(team.teamId(), new TeamCard(team.teamId(), null, null));
                    return new MyTeamRequest(
                            request,
                            schedule,
                            card,
                            team.categoryType(),
                            names.get(schedule.userId()),
                            team.handedOver());
                })
                .sorted(Comparator.comparing((MyTeamRequest item) ->
                                item.schedule().startAt().toInstant())
                        .thenComparing(item -> item.request().createdAt()))
                .toList();
    }
}
