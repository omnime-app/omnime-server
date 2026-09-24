package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/** 회차 예외의 메모리 대역. 일정은 함께 준 저장소에서 읽는다 — 소유 확인이 실제 어댑터와 같다. */
public final class InMemoryScheduleOccurrenceOverrides implements ScheduleOccurrenceOverrides {

    private final ScheduleRepository schedules;
    private final Map<UUID, OccurrenceOverrides> bySchedule = new HashMap<>();
    private int writes;

    public InMemoryScheduleOccurrenceOverrides(ScheduleRepository schedules) {
        this.schedules = schedules;
    }

    /** 시험이 미리 깔아 두는 예외. */
    public void given(UUID scheduleId, OccurrenceOverride override) {
        bySchedule.put(scheduleId, of(scheduleId).replacing(override.date(), Optional.of(override)));
    }

    /** 실제로 쓴 횟수(값이 같아 건너뛴 것은 세지 않는다). 버전이 오르는 횟수와 같다. */
    public int writes() {
        return writes;
    }

    @Override
    public Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds) {
        Map<UUID, OccurrenceOverrides> found = new LinkedHashMap<>();
        for (UUID scheduleId : scheduleIds) {
            OccurrenceOverrides overrides = bySchedule.get(scheduleId);
            if (overrides != null && !overrides.isEmpty()) {
                found.put(scheduleId, overrides);
            }
        }
        return found;
    }

    @Override
    public Optional<Written> write(UUID scheduleId, UUID userId, LocalDate date, Revision revision) {
        Optional<Schedule> schedule = schedules.findByIdAndUserId(scheduleId, userId);
        if (schedule.isEmpty()) {
            return Optional.empty();
        }
        OccurrenceOverrides current = of(scheduleId);
        Optional<OccurrenceOverride> previous = current.on(date);
        Optional<OccurrenceOverride> next = revision.next(schedule.get(), current);
        if (OccurrenceOverride.same(next, previous)) {
            return Optional.of(new Written(schedule.get(), previous, current));
        }
        OccurrenceOverrides written = current.replacing(date, next);
        bySchedule.put(scheduleId, written);
        writes++;
        return Optional.of(new Written(schedule.get(), previous, written));
    }

    /** 계열 저장이 하는 정리를 흉내 낸다. 실제 어댑터는 저장과 같은 트랜잭션에서 한다. */
    public void reconcile(Schedule before, Schedule after, ZoneId zone) {
        bySchedule.computeIfPresent(before.id(), (id, overrides) -> overrides.reconciled(before, after, zone));
    }

    /** 원래 날짜가 {@code date}이거나 뒤인 예외를 다른 계열로 옮긴다. 계열 쪼개기의 대역이 쓴다. */
    public void moveFrom(UUID from, LocalDate date, UUID to) {
        OccurrenceOverrides current = of(from);
        OccurrenceOverrides moving = current.onOrAfter(date);
        bySchedule.put(
                from,
                OccurrenceOverrides.of(current.all().stream()
                        .filter(override -> override.date().isBefore(date))
                        .toList()));
        OccurrenceOverrides target = of(to);
        for (OccurrenceOverride override : moving.all()) {
            target = target.replacing(override.date(), Optional.of(override));
        }
        bySchedule.put(to, target);
    }

    /** 계열을 지우면 함께 지워진다(ON DELETE CASCADE). */
    public void forget(UUID scheduleId) {
        bySchedule.remove(scheduleId);
    }
}
