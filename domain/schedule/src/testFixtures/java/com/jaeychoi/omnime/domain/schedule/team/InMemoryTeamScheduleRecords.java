package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 모임 일정 기록 대역. 시험이 일정을 모임 일정으로 바로 만들 수도 있다({@link #attach(UUID, UUID, UUID, TeamAudience, boolean)}). */
public final class InMemoryTeamScheduleRecords implements TeamScheduleRecords {

    private final Map<UUID, ScheduleTeam> teams = new HashMap<>();
    private final Map<UUID, TeamScheduleRequest> requests = new LinkedHashMap<>();
    private final Map<UUID, Set<Skip>> skips = new HashMap<>();

    private record Skip(UUID userId, LocalDate occurrenceDate) {}

    /** 이 일정을 모임 일정으로. */
    public ScheduleTeam attach(UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen) {
        return attach(scheduleId, ownerId, teamId, audience, applyOpen, TeamCategoryType.PLAIN);
    }

    /** 이 일정을 그 성격의 모임 일정으로. */
    public ScheduleTeam attach(
            UUID scheduleId,
            UUID ownerId,
            UUID teamId,
            TeamAudience audience,
            boolean applyOpen,
            TeamCategoryType categoryType) {
        ScheduleTeam team = new ScheduleTeam(scheduleId, ownerId, teamId, audience, applyOpen, null, categoryType);
        teams.put(scheduleId, team);
        return team;
    }

    /** 모임이 삭제 대기에 들어간 것처럼 숨긴다. */
    public void hide(UUID scheduleId, Instant at) {
        ScheduleTeam team = teams.get(scheduleId);
        teams.put(
                scheduleId,
                new ScheduleTeam(
                        team.scheduleId(),
                        team.ownerId(),
                        team.teamId(),
                        team.audience(),
                        team.applyOpen(),
                        at,
                        team.categoryType()));
    }

    /** 모임 일정 전부 — 다른 대역이 훑을 때. */
    public List<ScheduleTeam> allTeams() {
        return List.copyOf(teams.values());
    }

    @Override
    public Optional<ScheduleTeam> teamOf(UUID scheduleId) {
        return Optional.ofNullable(teams.get(scheduleId));
    }

    @Override
    public Map<UUID, ScheduleTeam> teamsOf(Collection<UUID> scheduleIds) {
        Map<UUID, ScheduleTeam> found = new HashMap<>();
        scheduleIds.forEach(id -> teamOf(id).ifPresent(team -> found.put(id, team)));
        return found;
    }

    @Override
    public void attach(ScheduleTeam team) {
        teams.put(team.scheduleId(), team);
    }

    @Override
    public List<ScheduleTeam> ofTeam(UUID teamId, TeamCategoryType type) {
        return teams.values().stream()
                .filter(team -> team.teamId().equals(teamId) && team.categoryType() == type)
                .toList();
    }

    @Override
    public Set<UUID> ownedOfTypes(UUID ownerId, Set<TeamCategoryType> types) {
        Set<UUID> found = new HashSet<>();
        teams.values().stream()
                .filter(team ->
                        team.ownerId().equals(ownerId) && types.contains(team.categoryType()) && !team.isHidden())
                .forEach(team -> found.add(team.scheduleId()));
        return found;
    }

    /** 이 일정의 응답 줄 전부 — 시험이 결과를 볼 때. */
    public List<TeamScheduleRequest> all(UUID scheduleId) {
        return requestsFor(scheduleId);
    }

    @Override
    public Map<UUID, List<TeamScheduleRequest>> requestsOf(Collection<UUID> scheduleIds, UUID userId) {
        Map<UUID, List<TeamScheduleRequest>> found = new HashMap<>();
        requests.values().stream()
                .filter(request -> scheduleIds.contains(request.scheduleId())
                        && request.userId().equals(userId))
                .forEach(request -> found.computeIfAbsent(request.scheduleId(), ignored -> new ArrayList<>())
                        .add(request));
        return found;
    }

    @Override
    public List<TeamScheduleRequest> requestsFor(UUID scheduleId) {
        return requests.values().stream()
                .filter(request -> request.scheduleId().equals(scheduleId))
                .toList();
    }

    @Override
    public Map<UUID, Integer> pendingApplicationCountsOf(Collection<UUID> scheduleIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        requests.values().stream()
                .filter(request -> scheduleIds.contains(request.scheduleId())
                        && request.is(TeamRequestKind.APPLY, TeamRequestStatus.PENDING))
                .forEach(request -> counts.merge(request.scheduleId(), 1, Integer::sum));
        return counts;
    }

    @Override
    public List<TeamScheduleRequest> requestsOf(UUID scheduleId, UUID userId) {
        return requests.values().stream()
                .filter(request -> request.scheduleId().equals(scheduleId)
                        && request.userId().equals(userId))
                .toList();
    }

    @Override
    public void save(TeamScheduleRequest request) {
        requests.put(request.id(), request);
    }

    @Override
    public void delete(TeamScheduleRequest request) {
        requests.remove(request.id());
    }

    @Override
    public Set<LocalDate> skipsOf(UUID scheduleId, UUID userId) {
        Set<LocalDate> found = new HashSet<>();
        skips.getOrDefault(scheduleId, Set.of()).stream()
                .filter(skip -> skip.userId().equals(userId))
                .forEach(skip -> found.add(skip.occurrenceDate()));
        return found;
    }

    @Override
    public void skip(UUID scheduleId, UUID userId, LocalDate occurrenceDate) {
        skips.computeIfAbsent(scheduleId, ignored -> new HashSet<>()).add(new Skip(userId, occurrenceDate));
    }
}
