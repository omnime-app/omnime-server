package com.jaeychoi.omnime.domain.team.schedule;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 시험 전용 모임 일정 창구. 답할 것(앞으로 일정·관리자 후보·가장 늦은 끝)을 시험이 정하고, 시킨 일(떼어 내기·숨기기)은 적어 둔다.
 * 아무것도 정하지 않으면 {@link TeamSchedules#NONE}처럼 일정이 없다.
 */
public final class RecordingTeamSchedules implements TeamSchedules {

    /** 떼어 낸 기록 한 줄. */
    public record Detached(UUID teamId, UUID userId, ScheduleManagers managers) {}

    private final Map<UUID, List<UpcomingTeamSchedule>> upcoming = new HashMap<>();
    private final Map<UUID, Instant> latestEnd = new HashMap<>();
    private final Map<UUID, List<ScheduleHandover>> handovers = new HashMap<>();
    private final Map<UUID, LeaveOutlook> outlooks = new HashMap<>();
    private final Map<UUID, TeamScheduleGlance> glances = new HashMap<>();
    private final List<Set<UUID>> summaryCalls = new ArrayList<>();
    private final Map<UUID, Integer> openUpcoming = new HashMap<>();
    private final List<Set<UUID>> openUpcomingCalls = new ArrayList<>();
    private final List<Detached> detached = new ArrayList<>();
    private final List<String> calls = new ArrayList<>();
    private final List<String> joined = new ArrayList<>();

    public RecordingTeamSchedules upcoming(UUID teamId, UpcomingTeamSchedule... schedules) {
        upcoming.put(teamId, List.of(schedules));
        return this;
    }

    public RecordingTeamSchedules latestEnd(UUID teamId, Instant end) {
        latestEnd.put(teamId, end);
        return this;
    }

    public RecordingTeamSchedules handovers(UUID userId, ScheduleHandover... needed) {
        handovers.put(userId, List.of(needed));
        return this;
    }

    public RecordingTeamSchedules outlook(UUID userId, LeaveOutlook outlook) {
        outlooks.put(userId, outlook);
        return this;
    }

    public RecordingTeamSchedules glance(UUID teamId, TeamScheduleGlance glance) {
        glances.put(teamId, glance);
        return this;
    }

    /** 멤버 모두에게 보낸 앞으로 일정 수. */
    public RecordingTeamSchedules openUpcoming(UUID teamId, int count) {
        openUpcoming.put(teamId, count);
        return this;
    }

    /** 앞으로 일정 수를 물은 모임 묶음 — 부를 때마다 한 줄. */
    public List<Set<UUID>> openUpcomingCalls() {
        return List.copyOf(openUpcomingCalls);
    }

    /** 요약을 물은 모임 묶음 — 부를 때마다 한 줄. */
    public List<Set<UUID>> summaryCalls() {
        return List.copyOf(summaryCalls);
    }

    public List<Detached> detached() {
        return List.copyOf(detached);
    }

    /** 들어온 멤버 알림 — {@code <teamId>:<userId>} 차례대로. */
    public List<String> joined() {
        return List.copyOf(joined);
    }

    /** {@code hide:<teamId>}·{@code unhide:<teamId>}·{@code purge:<teamId>}·{@code archived:<teamId>} 차례대로. */
    public List<String> calls() {
        return List.copyOf(calls);
    }

    @Override
    public List<UpcomingTeamSchedule> upcomingOf(UUID teamId) {
        return upcoming.getOrDefault(teamId, List.of());
    }

    @Override
    public Optional<Instant> latestUpcomingEndOf(UUID teamId) {
        return Optional.ofNullable(latestEnd.get(teamId));
    }

    @Override
    public List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId) {
        return handovers.getOrDefault(userId, List.of());
    }

    @Override
    public LeaveOutlook leaveOutlookOf(UUID teamId, UUID userId) {
        return outlooks.getOrDefault(userId, LeaveOutlook.none());
    }

    @Override
    public Map<UUID, TeamScheduleGlance> summariesFor(UUID userId, Set<UUID> teamIds) {
        summaryCalls.add(Set.copyOf(teamIds));
        Map<UUID, TeamScheduleGlance> found = new HashMap<>();
        teamIds.forEach(teamId -> {
            TeamScheduleGlance glance = glances.get(teamId);
            if (glance != null) {
                found.put(teamId, glance);
            }
        });
        return found;
    }

    @Override
    public Map<UUID, Integer> openUpcomingCountsOf(Set<UUID> teamIds) {
        openUpcomingCalls.add(Set.copyOf(teamIds));
        Map<UUID, Integer> found = new HashMap<>();
        teamIds.forEach(teamId -> {
            Integer count = openUpcoming.get(teamId);
            if (count != null) {
                found.put(teamId, count);
            }
        });
        return found;
    }

    @Override
    public void detach(UUID teamId, UUID userId, ScheduleManagers managers) {
        detached.add(new Detached(teamId, userId, managers));
    }

    @Override
    public void hide(UUID teamId) {
        calls.add("hide:" + teamId);
    }

    @Override
    public void unhide(UUID teamId) {
        calls.add("unhide:" + teamId);
    }

    @Override
    public void purge(UUID teamId) {
        calls.add("purge:" + teamId);
    }

    @Override
    public void memberJoined(UUID teamId, UUID userId) {
        joined.add(teamId + ":" + userId);
    }

    @Override
    public void archived(UUID teamId) {
        calls.add("archived:" + teamId);
    }
}
