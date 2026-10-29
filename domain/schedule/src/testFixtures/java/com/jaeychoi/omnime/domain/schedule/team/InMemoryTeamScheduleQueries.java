package com.jaeychoi.omnime.domain.schedule.team;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 모임 일정 목록 대역. 보이는지는 {@link MyPlace}로 바로 가른다 — 실제 어댑터의 SQL이 같은 뜻인지는 실제 DB를 띄우는 시험
 * ({@code TeamScheduleListPersistenceTest})이 본다.
 */
public final class InMemoryTeamScheduleQueries implements TeamScheduleQueries {

    private final InMemoryScheduleRepository schedules;
    private final InMemoryScheduleMembers members;
    private final InMemoryTeamScheduleRecords records;

    public InMemoryTeamScheduleQueries(
            InMemoryScheduleRepository schedules,
            InMemoryScheduleMembers members,
            InMemoryTeamScheduleRecords records) {
        this.schedules = schedules;
        this.members = members;
        this.records = records;
    }

    @Override
    public List<UUID> visibleIn(
            UUID teamId,
            UUID viewer,
            boolean teamOwner,
            TeamScheduleScope scope,
            OffsetDateTime anchor,
            ScheduleCursor after,
            int limit) {
        boolean upcoming = scope == TeamScheduleScope.UPCOMING;
        Comparator<Schedule> order = Comparator.comparing(
                        (Schedule schedule) -> schedule.startAt().toInstant())
                .thenComparing(Schedule::id);
        return records.allTeams().stream()
                .filter(team -> team.teamId().equals(teamId) && !team.isHidden() && !team.isShift())
                .filter(team -> visible(team, viewer, teamOwner))
                .flatMap(team -> schedules.findById(team.scheduleId()).stream())
                .filter(schedule -> upcoming == notOver(schedule, anchor))
                .filter(schedule -> after == null || afterCursor(schedule, after, upcoming))
                .sorted(upcoming ? order : order.reversed())
                .limit(limit)
                .map(Schedule::id)
                .toList();
    }

    @Override
    public List<UUID> dismissedUpcomingIn(UUID teamId, UUID viewer, OffsetDateTime anchor) {
        return records.allTeams().stream()
                .filter(team -> team.teamId().equals(teamId) && !team.isHidden() && !team.isShift())
                .filter(team ->
                        !records.dismissedOf(List.of(team.scheduleId()), viewer).isEmpty())
                .flatMap(team -> schedules.findById(team.scheduleId()).stream())
                .filter(schedule -> notOver(schedule, anchor))
                .map(Schedule::id)
                .toList();
    }

    @Override
    public Map<UUID, Integer> openUpcomingCountsIn(Collection<UUID> teamIds, OffsetDateTime anchor) {
        Map<UUID, Integer> counts = new HashMap<>();
        records.allTeams().stream()
                .filter(team -> teamIds.contains(team.teamId()) && !team.isHidden())
                .filter(team -> team.audience() == TeamAudience.ALL)
                .filter(team -> schedules
                        .findById(team.scheduleId())
                        .filter(schedule -> schedule.status() != ScheduleStatus.CANCELLED)
                        .filter(schedule -> notOver(schedule, anchor))
                        .isPresent())
                .forEach(team -> counts.merge(team.teamId(), 1, Integer::sum));
        return counts;
    }

    @Override
    public List<TeamScheduleRequest> pendingAnswersOf(UUID userId) {
        return records.allTeams().stream()
                .filter(team -> !team.isHidden())
                .flatMap(team -> records.requestsOf(team.scheduleId(), userId).stream())
                .filter(request ->
                        request.status() == TeamRequestStatus.PENDING && request.kind() != TeamRequestKind.APPLY)
                .sorted(Comparator.comparing(TeamScheduleRequest::createdAt))
                .toList();
    }

    private boolean visible(ScheduleTeam team, UUID viewer, boolean teamOwner) {
        boolean owner = team.ownerId().equals(viewer);
        boolean member = !owner && members.find(team.scheduleId(), viewer).isPresent();
        return MyPlace.decide(
                        owner,
                        member,
                        Optional.of(teamOwner ? TeamMemberRole.OWNER : TeamMemberRole.MEMBER),
                        team.acceptsApplications(),
                        records.requestsOf(team.scheduleId(), viewer),
                        team.categoryType().includesWholeTeam())
                .isPresent();
    }

    private static boolean notOver(Schedule schedule, OffsetDateTime anchor) {
        if (schedule.recurrence() != ScheduleRecurrence.NONE) {
            return schedule.recurrenceEndAt() == null
                    || !schedule.recurrenceEndAt().isBefore(anchor);
        }
        OffsetDateTime end = schedule.endAt() == null ? schedule.startAt() : schedule.endAt();
        return !end.isBefore(anchor);
    }

    private static boolean afterCursor(Schedule schedule, ScheduleCursor cursor, boolean upcoming) {
        int byStart = schedule.startAt().toInstant().compareTo(cursor.startAt().toInstant());
        int compared = byStart != 0 ? byStart : schedule.id().compareTo(cursor.id());
        return upcoming ? compared > 0 : compared < 0;
    }

    /** 같은 방에서 온 모임 일정 — 시험이 {@code fromRoom}에 "팀|플랫폼|방" 키로 심는다. */
    public final java.util.Set<String> fromRoom = new java.util.HashSet<>();

    @Override
    public boolean hasFromRoom(
            UUID teamId, String platform, String roomId, java.time.OffsetDateTime from, java.time.OffsetDateTime to) {
        return fromRoom.contains(teamId + "|" + platform + "|" + roomId);
    }
}
