package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** 모임 일정 기록 대역. 일정을 모임 일정으로 만드는 일({@link #attach})은 시험이 직접 한다 — 만들기는 다음 묶음의 몫이다. */
public final class InMemoryTeamScheduleRecords implements TeamScheduleRecords {

    private final Map<UUID, ScheduleTeam> teams = new HashMap<>();
    private final Map<UUID, TeamScheduleRequest> requests = new LinkedHashMap<>();
    private final Map<UUID, Set<Skip>> skips = new HashMap<>();

    private record Skip(UUID userId, LocalDate occurrenceDate) {}

    /** 이 일정을 모임 일정으로. */
    public ScheduleTeam attach(UUID scheduleId, UUID ownerId, UUID teamId, TeamAudience audience, boolean applyOpen) {
        ScheduleTeam team = new ScheduleTeam(scheduleId, ownerId, teamId, audience, applyOpen, null);
        teams.put(scheduleId, team);
        return team;
    }

    /** 모임이 삭제 대기에 들어간 것처럼 숨긴다. */
    public void hide(UUID scheduleId, Instant at) {
        ScheduleTeam team = teams.get(scheduleId);
        teams.put(
                scheduleId,
                new ScheduleTeam(
                        team.scheduleId(), team.ownerId(), team.teamId(), team.audience(), team.applyOpen(), at));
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
