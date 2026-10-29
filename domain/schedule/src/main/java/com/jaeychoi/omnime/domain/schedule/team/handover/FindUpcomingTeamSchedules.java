package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 모임의 앞으로 일정(설계 6절) — 모임 삭제 막기, 끝나는 날 앞당기기 막기, 나가기 전 관리자 고르기가 묻는다. 숨긴 일정(삭제 대기 모임)은
 * 세지 않는다. "앞으로"의 뜻은 {@link TeamScheduleSpan}이 정한다 — 앞으로 회차가 남은 반복 일정도 앞으로 일정이다.
 */
@RequiredArgsConstructor
public class FindUpcomingTeamSchedules {

    private final TeamScheduleRecords records;
    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final ScheduleMembers members;
    private final Clock clock;

    /**
     * 앞으로 일정, 다음 회차가 이른 차례. 근무표가 만든 근무는 세지 않는다 — 근무는 앱에서 지울 수 없어 모임 삭제·끝나는 날을 막으면 풀
     * 길이 없다. 근무는 근무표가 가지고 모임이 지워질 때 함께 지움 표시된다.
     */
    public List<UpcomingSchedule> of(UUID teamId) {
        return upcoming(
                records.ofTeam(teamId).stream().filter(team -> !team.isShift()).toList());
    }

    /**
     * 앞으로 일정 중 가장 늦게 끝나는 때. 끝없는 반복이 하나라도 있으면 그 하나가 답이다({@link UpcomingSchedule#isEndless}). 앞으로
     * 일정이 없으면 비어 있다.
     */
    public Optional<UpcomingSchedule> latestEndingOf(UUID teamId) {
        return of(teamId).stream()
                .max(Comparator.comparing(
                        (UpcomingSchedule schedule) -> schedule.isEndless() ? Instant.MAX : schedule.endsAt()));
    }

    /**
     * 이 사람이 주인인 앞으로 일정 중 관리자를 골라야 하는 것과 그 후보(그 일정의 참여자). 참여자가 없는 일정은 고를 것이 없어 빠진다 —
     * 나가면 지워진다.
     */
    public List<HandoverCandidates> handoversOf(UUID teamId, UUID userId) {
        return leaveForecastOf(teamId, userId).needsManager();
    }

    /** 이 사람이 지금 나가면 일정에 생기는 일. 바꾸지 않는다. */
    public LeaveForecast leaveForecastOf(UUID teamId, UUID userId) {
        Instant now = clock.instant();
        List<ScheduleTeam> involved = records.involving(teamId, userId).stream()
                .filter(team -> !team.isHidden())
                .toList();
        int leavingCalendar = (int) involved.stream()
                .filter(team -> team.ownerId().equals(userId)
                        || members.find(team.scheduleId(), userId).isPresent())
                .count();
        List<HandoverCandidates> needsManager = new ArrayList<>();
        List<UpcomingSchedule> deleted = new ArrayList<>();
        int autoHandedOver = 0;
        List<ScheduleTeam> owned =
                involved.stream().filter(team -> team.ownerId().equals(userId)).toList();
        for (TeamScheduleSpan span : spansOf(owned)) {
            List<UUID> candidates = members.membersOf(span.schedule().id()).stream()
                    .map(ScheduleMember::userId)
                    .filter(member -> !member.equals(userId))
                    .toList();
            if (!span.upcomingAt(now)) {
                autoHandedOver += candidates.isEmpty() ? 0 : 1;
            } else if (candidates.isEmpty()) {
                deleted.add(upcoming(span, now));
            } else {
                needsManager.add(new HandoverCandidates(
                        span.schedule().id(), span.schedule().title(), span.nextStartAt(now), candidates));
            }
        }
        needsManager.sort(Comparator.comparing(HandoverCandidates::startAt));
        deleted.sort(Comparator.comparing(UpcomingSchedule::startAt));
        return new LeaveForecast(leavingCalendar, needsManager, deleted, autoHandedOver);
    }

    private List<UpcomingSchedule> upcoming(List<ScheduleTeam> teams) {
        Instant now = clock.instant();
        return spansOf(teams).stream()
                .filter(span -> span.upcomingAt(now))
                .map(span -> upcoming(span, now))
                .sorted(Comparator.comparing(UpcomingSchedule::startAt).thenComparing(UpcomingSchedule::scheduleId))
                .toList();
    }

    private static UpcomingSchedule upcoming(TeamScheduleSpan span, Instant now) {
        return new UpcomingSchedule(
                span.schedule().id(),
                span.schedule().title(),
                span.nextStartAt(now),
                span.schedule().userId(),
                span.lastEndAfter(now).orElse(null));
    }

    /** 숨기지 않은 일정을 주인마다 한 번에 읽어 회차 예외와 함께 펼친다. */
    private List<TeamScheduleSpan> spansOf(List<ScheduleTeam> teams) {
        List<Schedule> loaded = teams.stream()
                .filter(team -> !team.isHidden())
                .collect(Collectors.groupingBy(ScheduleTeam::ownerId))
                .entrySet()
                .stream()
                .flatMap(owner -> schedules
                        .findAllByIdInAndUserId(
                                owner.getValue().stream()
                                        .map(ScheduleTeam::scheduleId)
                                        .toList(),
                                owner.getKey())
                        .stream())
                .toList();
        Map<UUID, OccurrenceOverrides> exceptions = overrides.of(loaded.stream()
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                .map(Schedule::id)
                .toList());
        return loaded.stream()
                .map(schedule -> TeamScheduleSpan.of(
                        schedule, exceptions.getOrDefault(schedule.id(), OccurrenceOverrides.none())))
                .toList();
    }
}
