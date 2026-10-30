package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.ZoneId;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * 계열 쪼개기의 메모리 대역. 실제 어댑터가 한 트랜잭션으로 하는 일을 같은 차례로 흉내 낸다. 받은 계획은 {@link #lastPlan()}으로
 * 들여다본다.
 */
public final class InMemoryScheduleSeriesSplits implements ScheduleSeriesSplits {

    private final ScheduleRepository schedules;
    private final InMemoryScheduleOccurrenceOverrides overrides;
    private final InMemoryScheduleCompletions completions;
    private final ZoneId zone;
    private SeriesSplit lastPlan;

    public InMemoryScheduleSeriesSplits(
            ScheduleRepository schedules,
            InMemoryScheduleOccurrenceOverrides overrides,
            InMemoryScheduleCompletions completions,
            ZoneId zone) {
        this.schedules = schedules;
        this.overrides = overrides;
        this.completions = completions;
        this.zone = zone;
    }

    public SeriesSplit lastPlan() {
        return lastPlan;
    }

    @Override
    public Split apply(SeriesSplit plan) {
        lastPlan = plan;
        Schedule next = schedules.save(plan.next());
        overrides.moveFrom(plan.before().id(), plan.from(), next.id());
        completions.moveFrom(plan.before().id(), plan.from(), next.id());
        Schedule ended = schedules.save(plan.ended());
        overrides.reconcile(plan.before(), ended, zone);
        overrides.reconcile(withId(plan.before(), next), next, zone);
        return new Split(Optional.of(ended), next);
    }

    /** 옮겨 온 예외를 새 계열 규칙으로 맞출 때 쓰는 "전" 계열 — 옛 계열의 규칙에 새 계열의 id. */
    private static Schedule withId(Schedule before, Schedule next) {
        return new Schedule(
                next.id(),
                before.userId(),
                before.title(),
                before.description(),
                before.startAt(),
                before.endAt(),
                before.allDay(),
                before.timezone(),
                before.location(),
                before.color(),
                before.categoryId(),
                before.source(),
                before.readOnly(),
                before.interpretationId(),
                before.origin(),
                before.externalCalendar(),
                before.status(),
                before.reminderMinutesBeforeList(),
                before.recurrence(),
                before.recurrenceEndAt(),
                before.recurrenceWeekdays(),
                before.anniversarySinceYear(),
                before.milestoneDays());
    }
}
