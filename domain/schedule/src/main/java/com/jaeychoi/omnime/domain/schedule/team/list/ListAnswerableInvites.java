package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
 * AI 대화의 참여 답("토요일 러닝 갈게")이 고를 참여 요청 — 아직 시작 전인 것 중 기다리는 것과 불참한 것({@link
 * TeamScheduleQueries#answerableInvitesOf}). {@link ListMyTeamRequests}와 같은 조건으로 거른다: 진행 중인 모임이고 내가 아직
 * 멤버인 것만. 시작이 이른 차례.
 */
@RequiredArgsConstructor
public class ListAnswerableInvites {

    private final TeamScheduleQueries queries;
    private final JoinedScheduleQueries schedules;
    private final TeamScheduleRecords records;
    private final ScheduleMembers members;
    private final TeamDirectory teams;
    private final Clock clock;

    public List<MyTeamRequest> list(UUID userId) {
        List<TeamScheduleRequest> found =
                queries.answerableInvitesOf(userId, OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC));
        if (found.isEmpty()) {
            return List.of();
        }
        Set<UUID> ids = found.stream().map(TeamScheduleRequest::scheduleId).collect(Collectors.toSet());
        Map<UUID, Schedule> byId =
                schedules.findAllByIdIn(ids).stream().collect(Collectors.toMap(Schedule::id, Function.identity()));
        Map<UUID, ScheduleTeam> teamOf = records.teamsOf(ids);
        Map<UUID, Boolean> answerable = new HashMap<>();
        teamOf.values()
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
        return found.stream()
                .filter(request -> byId.containsKey(request.scheduleId())
                        && teamOf.containsKey(request.scheduleId())
                        && open.contains(teamOf.get(request.scheduleId()).teamId()))
                .map(request -> {
                    Schedule schedule = byId.get(request.scheduleId());
                    ScheduleTeam team = teamOf.get(request.scheduleId());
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
