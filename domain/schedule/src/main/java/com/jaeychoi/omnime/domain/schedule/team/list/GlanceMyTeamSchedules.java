package com.jaeychoi.omnime.domain.schedule.team.list;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 내 모임 목록의 한 줄에 싣는 일정 쪽 요약 — 모임마다 내 캘린더의 다음 일정과 내가 관리하는 일정에 기다리는 참여 신청 수. 읽을 때 센다(저장하는
 * 칸이 없다).
 *
 * <ul>
 *   <li>다음 일정 — 그 모임 일정 중 내 캘린더에 든 것(주인·멤버, 숨긴 것 제외)의 회차 중 아직 끝나지 않은 가장 이른 것. 진행 중인 회차도
 *       다음 일정이다. 반복은 회차 예외(옮김·지움)와 내가 빠진 회차를 따라 펼친다({@link ListScheduleOccurrences#overridesOf(UUID,
 *       Collection)}). 취소한 일정은 세지 않는다. 회차 조회의 상한({@code schedule.occurrences.max-range-days})까지만 내다보고 그
 *       뒤면 없다.
 *   <li>기다리는 신청 — 그중 내가 주인(만든 사람·넘겨받은 관리자)인 일정의 기다리는 참여 신청 수.
 * </ul>
 *
 * <p>모임 수와 상관없이 조회가 고정이다 — 내 캘린더의 모임 일정, 일정 내용, (반복이 있으면) 회차 예외와 내 빠짐, (주인 일정이 있으면) 신청 수.
 */
@RequiredArgsConstructor
public class GlanceMyTeamSchedules {

    private final TeamScheduleRecords records;
    private final JoinedScheduleQueries schedules;
    private final ListScheduleOccurrences occurrences;
    private final int lookaheadDays;
    private final Clock clock;

    /** 모임마다의 요약. 내 캘린더에 이 모임 일정이 하나도 없으면 그 모임은 결과에 없다. */
    public Map<UUID, MyTeamGlance> of(UUID userId, Collection<UUID> teamIds) {
        if (teamIds.isEmpty()) {
            return Map.of();
        }
        List<ScheduleTeam> mine = records.inCalendarOf(userId, teamIds);
        if (mine.isEmpty()) {
            return Map.of();
        }
        Map<UUID, ScheduleTeam> byId =
                mine.stream().collect(Collectors.toMap(ScheduleTeam::scheduleId, Function.identity()));
        Set<UUID> owned = mine.stream()
                .filter(team -> team.ownerId().equals(userId))
                .map(ScheduleTeam::scheduleId)
                .collect(Collectors.toSet());
        Map<UUID, Integer> pending = owned.isEmpty() ? Map.of() : records.pendingApplicationCountsOf(owned);
        List<Schedule> loaded = schedules.findAllByIdIn(byId.keySet()).stream()
                .filter(schedule -> schedule.status() != ScheduleStatus.CANCELLED)
                .toList();
        Map<UUID, OccurrenceOverrides> exceptions = occurrences.overridesOf(userId, loaded);
        OffsetDateTime from = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        OffsetDateTime to = from.plusDays(lookaheadDays);

        Map<UUID, ScheduleOccurrence> next = new HashMap<>();
        for (Schedule schedule : loaded) {
            ScheduleOccurrences.of(
                            schedule,
                            schedule.timezone(),
                            exceptions.getOrDefault(schedule.id(), OccurrenceOverrides.none()))
                    .firstWithin(from, to)
                    .ifPresent(occurrence ->
                            next.merge(byId.get(schedule.id()).teamId(), occurrence, GlanceMyTeamSchedules::earlier));
        }
        Map<UUID, MyTeamGlance> glances = new HashMap<>();
        mine.stream().map(ScheduleTeam::teamId).distinct().forEach(teamId -> {
            int applications = mine.stream()
                    .filter(team -> team.teamId().equals(teamId) && owned.contains(team.scheduleId()))
                    .mapToInt(team -> pending.getOrDefault(team.scheduleId(), 0))
                    .sum();
            Optional<NextTeamOccurrence> upcoming = Optional.ofNullable(next.get(teamId))
                    .map(occurrence -> new NextTeamOccurrence(
                            occurrence, byId.get(occurrence.schedule().id()).categoryType()));
            glances.put(teamId, new MyTeamGlance(upcoming, applications));
        });
        return glances;
    }

    /** 시작이 이른 쪽. 같으면 일정 id가 작은 쪽 — 어느 차례로 읽어도 같은 답이다. */
    private static ScheduleOccurrence earlier(ScheduleOccurrence left, ScheduleOccurrence right) {
        Comparator<ScheduleOccurrence> order = Comparator.comparing(
                        (ScheduleOccurrence occurrence) -> occurrence.startAt().toInstant())
                .thenComparing(occurrence -> occurrence.schedule().id());
        return order.compare(left, right) <= 0 ? left : right;
    }
}
