package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 함께하는 챌린지 — 공유된 챌린지는 사람마다 체크하고, 그 회차에 셀 사람이 <b>모두</b> 체크하면 완료다(2026-09-26 결정).
 * 완료는 지금처럼 {@link ScheduleCompletions}에 적는다 — 연속·완료 수·위젯이 그대로 그것을 읽는다. 할 일은 여기를 지나지
 * 않는다(한 사람이 체크하면 모두 완료).
 *
 * <p><b>누구를 세나.</b> 공유한 사람은 늘. 모임 일정에서 그 회차에 빠진 사람(회차별 빠짐)은 그 회차만 세지 않는다. 함께하는 사람은 체크할 수 있는 자리(체크만 가능·편집 가능)에 있던 기간이 그 회차를
 * 덮을 때만 — 회차가 시작할 때 이미 있었고 끝날 때까지 남아 있었다({@link CheckPeriod#covers}). 그래서 끝난 회차는 나중에
 * 누가 들고 나도 바뀌지 않는다.
 *
 * <p><b>함께하는 챌린지인가.</b> 소유자 종류의 성격이 챌린지이고, 체크할 수 있는 자리로 함께한 사람이 한 번이라도 있었다.
 * 보기만 가능한 사람만 있는 챌린지는 혼자 하는 챌린지와 같다.
 */
@RequiredArgsConstructor
public class TogetherChallenges {

    static final String CHALLENGE = "CHALLENGE";

    /** 사람이 빠진 뒤 다시 셀 회차를 찾는 구간. 끝나지 않은 회차는 오늘 앞뒤 하루 안에 있다(시간대 차이). */
    private static final int OPEN_DAYS = 2;

    private final TogetherLedger ledger;
    private final ScheduleCompletions completions;
    private final ScheduleMembers members;
    private final ScheduleRepository schedules;
    private final TogetherEvents events;
    private final Clock clock;
    /** 모임 일정의 회차별 빠짐 — 그 회차에 빠진 사람은 그 회차의 분모에서 빠진다. */
    private final TeamScheduleRecords teamRecords;

    /** 모임 일정을 모르는 조립. */
    public TogetherChallenges(
            TogetherLedger ledger,
            ScheduleCompletions completions,
            ScheduleMembers members,
            ScheduleRepository schedules,
            TogetherEvents events,
            Clock clock) {
        this(ledger, completions, members, schedules, events, clock, TeamScheduleRecords.NONE);
    }

    public boolean isTogether(Schedule schedule) {
        return CHALLENGE.equals(
                        members.ownerCategoryTypesOf(List.of(schedule.id())).get(schedule.id()))
                && ledger.periodsOf(List.of(schedule.id())).containsKey(schedule.id());
    }

    /** 내 체크를 적고 그 회차를 다시 센다. 모두 해냈으면 완료를 적는다. */
    public void check(Schedule schedule, LocalDate key, UUID userId) {
        ledger.check(schedule.id(), key, userId, clock.instant());
        settle(schedule, key, userId);
    }

    /** 내 체크를 지우고 그 회차를 다시 센다. 완료였으면 풀린다. */
    public void uncheck(Schedule schedule, LocalDate key, UUID userId) {
        ledger.uncheck(schedule.id(), key, userId);
        settle(schedule, key, null);
    }

    /**
     * 사람이 빠진 뒤(나가기·빼기·보기만 가능으로 바꾸기·공유 멈추기). 아직 끝나지 않은 회차 중 남은 사람이 모두 해낸 것을
     * 완료로 적는다.
     */
    public void settleOpen(UUID ownerId, UUID scheduleId) {
        Optional<Schedule> found = schedules.findByIdAndUserId(scheduleId, ownerId);
        if (found.isEmpty() || !isTogether(found.get())) {
            return;
        }
        Schedule schedule = found.get();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, schedule.timezone());
        Map<LocalDate, List<UUID>> checks = ledger.checksIn(
                        List.of(scheduleId), today.minusDays(OPEN_DAYS), today.plusDays(OPEN_DAYS))
                .getOrDefault(scheduleId, Map.of());
        for (LocalDate key : checks.keySet()) {
            if (window(schedule, key).end().isAfter(now)) {
                settle(schedule, key, null);
            }
        }
    }

    /**
     * 오늘 회차에서 아직 안 한 사람. 누구 한 명이라도 했고 아직 모두는 아닐 때만 — 아무도 안 했으면 조용히 둔다(저녁 알림은
     * "나 때문에 끊긴다"를 막는 것이다). 회차가 없는 날·이미 끝난 회차는 비어 있다.
     */
    public Optional<Waiting> waitingToday(UUID ownerId, UUID scheduleId) {
        Optional<Schedule> found = schedules.findByIdAndUserId(scheduleId, ownerId);
        if (found.isEmpty() || !isTogether(found.get())) {
            return Optional.empty();
        }
        Schedule schedule = found.get();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, schedule.timezone());
        Optional<ScheduleOccurrence> occurrence =
                ScheduleOccurrences.of(schedule, schedule.timezone()).original(today);
        Window window = window(schedule, today);
        if (occurrence.isEmpty() || !window.end().isAfter(now)) {
            return Optional.empty();
        }
        Set<UUID> counted = participants(
                schedule,
                ledger.periodsOf(List.of(scheduleId)).getOrDefault(scheduleId, List.of()),
                today,
                skippedOn(scheduleId, today));
        List<UUID> checked = ledger
                .checksIn(List.of(scheduleId), today, today)
                .getOrDefault(scheduleId, Map.of())
                .getOrDefault(today, List.of())
                .stream()
                .filter(counted::contains)
                .toList();
        if (checked.isEmpty() || checked.size() == counted.size()) {
            return Optional.empty();
        }
        List<UUID> waiting =
                counted.stream().filter(user -> !checked.contains(user)).toList();
        return Optional.of(new Waiting(
                schedule, today, occurrence.get().allDay(), window.end(), checked.size(), counted.size(), waiting));
    }

    /**
     * 오늘 회차에서 아직 안 한 사람들.
     *
     * @param endsAt 회차가 끝나는 때 — 시각이 있는 회차의 저녁 알림은 이 한 시간 전이다
     */
    public record Waiting(
            Schedule schedule,
            LocalDate date,
            boolean allDay,
            Instant endsAt,
            int checked,
            int of,
            List<UUID> waiting) {}

    /**
     * 보는 사람의 모습. 함께하는 챌린지만 결과에 있다. 목록 한 화면에 조회가 셋이다(성격, 기간, 체크).
     *
     * @param from 이 날부터(포함)
     * @param to 이 날까지(포함)
     */
    public Map<UUID, TogetherView> viewsOf(Collection<Schedule> listed, UUID viewer, LocalDate from, LocalDate to) {
        if (listed.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = listed.stream().map(Schedule::id).distinct().toList();
        Map<UUID, String> types = members.ownerCategoryTypesOf(ids);
        List<UUID> challenges =
                ids.stream().filter(id -> CHALLENGE.equals(types.get(id))).toList();
        if (challenges.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<CheckPeriod>> periods = ledger.periodsOf(challenges);
        if (periods.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Map<LocalDate, List<UUID>>> checks = ledger.checksIn(periods.keySet(), from, to);
        Map<UUID, Map<LocalDate, Set<UUID>>> skips = teamRecords.skipsFor(periods.keySet());
        Map<UUID, TogetherView> views = new HashMap<>();
        for (Schedule schedule : listed) {
            List<CheckPeriod> own = periods.get(schedule.id());
            if (own == null || views.containsKey(schedule.id())) {
                continue;
            }
            int current =
                    1 + (int) own.stream().filter(period -> period.to() == null).count();
            List<TogetherDay> days = new ArrayList<>();
            checks.getOrDefault(schedule.id(), Map.of()).entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> {
                        Set<UUID> counted = participants(
                                schedule,
                                own,
                                entry.getKey(),
                                skips.getOrDefault(schedule.id(), Map.of()).getOrDefault(entry.getKey(), Set.of()));
                        int checked = (int) entry.getValue().stream()
                                .filter(counted::contains)
                                .count();
                        days.add(new TogetherDay(
                                entry.getKey(),
                                checked,
                                counted.size(),
                                entry.getValue().contains(viewer)));
                    });
            views.put(schedule.id(), new TogetherView(current, List.copyOf(days)));
        }
        return views;
    }

    private void settle(Schedule schedule, LocalDate key, UUID actor) {
        UUID id = schedule.id();
        Set<UUID> counted = participants(
                schedule, ledger.periodsOf(List.of(id)).getOrDefault(id, List.of()), key, skippedOn(id, key));
        List<UUID> checked =
                ledger.checksIn(List.of(id), key, key).getOrDefault(id, Map.of()).getOrDefault(key, List.of()).stream()
                        .filter(counted::contains)
                        .toList();
        boolean complete = checked.size() == counted.size();
        boolean wasComplete = completions
                .datesIn(List.of(id), key, key)
                .getOrDefault(id, List.of())
                .contains(key);
        if (complete && !wasComplete) {
            completions.complete(id, key, clock.instant());
            events.completed(schedule, key, List.copyOf(counted));
        } else if (!complete && wasComplete) {
            completions.uncomplete(id, key);
        }
        if (actor != null && !complete && checked.contains(actor)) {
            List<UUID> waiting =
                    counted.stream().filter(user -> !checked.contains(user)).toList();
            events.checked(schedule, key, actor, checked, waiting);
        }
    }

    /** 그 회차에 셀 사람. 공유한 사람이 맨 앞이다. 그 회차에서 빠진 사람(모임 일정의 회차별 빠짐)은 세지 않는다. */
    private Set<UUID> participants(Schedule schedule, List<CheckPeriod> periods, LocalDate key, Set<UUID> skipped) {
        Window window = window(schedule, key);
        Set<UUID> counted = new LinkedHashSet<>();
        counted.add(schedule.userId());
        periods.stream()
                .filter(period -> period.covers(window.start(), window.end()))
                .filter(period -> !skipped.contains(period.userId()))
                .forEach(period -> counted.add(period.userId()));
        return counted;
    }

    private Set<UUID> skippedOn(UUID scheduleId, LocalDate key) {
        return teamRecords
                .skipsFor(List.of(scheduleId))
                .getOrDefault(scheduleId, Map.of())
                .getOrDefault(key, Set.of());
    }

    /** 회차의 원래 시작과 끝. 회차가 아닌 날이면 그날 하루다. */
    private static Window window(Schedule schedule, LocalDate key) {
        Optional<ScheduleOccurrence> occurrence =
                ScheduleOccurrences.of(schedule, schedule.timezone()).original(key);
        Instant dayStart = key.atStartOfDay(schedule.timezone()).toInstant();
        if (occurrence.isEmpty()) {
            return new Window(
                    dayStart, key.plusDays(1).atStartOfDay(schedule.timezone()).toInstant());
        }
        Instant start = occurrence.get().startAt().toInstant();
        Instant end = occurrence.get().endAt() == null
                        || !occurrence.get().endAt().toInstant().isAfter(start)
                ? occurrence.get().allDay()
                        ? occurrence.get().startAt().plusDays(1).toInstant()
                        : start
                : occurrence.get().endAt().toInstant();
        return new Window(start, end);
    }

    private record Window(Instant start, Instant end) {}
}
