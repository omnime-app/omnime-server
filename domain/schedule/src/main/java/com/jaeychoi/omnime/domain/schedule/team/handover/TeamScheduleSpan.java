package com.jaeychoi.omnime.domain.schedule.team.handover;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;

/**
 * 모임 일정 하나가 언제까지 도는지 — "앞으로 일정"과 "지난 일정"을 가르고, 마지막 회차가 끝나는 때를 센다. 회차는 일정 자신의 시간대로
 * 펼치고 회차 예외를 따른다(정기 작업의 응답 닫기와 같다).
 *
 * <ul>
 *   <li>반복하지 않는 일정 — 끝(없으면 시작)이 지나지 않았으면 앞으로 일정이다.
 *   <li>반복 일정 — 지금 진행 중이거나 앞으로 시작하는 회차가 남았으면 앞으로 일정이다(지운 회차는 세지 않고, 옮긴 회차는 옮긴
 *       시각으로 센다). 반복 끝이 없으면 끝없이 돈다.
 *   <li>며칠째 기념일 — 마지막 회차(가장 큰 며칠째)의 날이 지나지 않았으면 앞으로 일정이다.
 *   <li>아직 시작하지 않은 일정은 언제나 앞으로 일정이다.
 * </ul>
 */
public record TeamScheduleSpan(Schedule schedule, ScheduleOccurrences occurrences) {

    public static TeamScheduleSpan of(Schedule schedule, OccurrenceOverrides overrides) {
        return new TeamScheduleSpan(schedule, ScheduleOccurrences.of(schedule, schedule.timezone(), overrides));
    }

    /** {@code now}에 끝나지 않았는가. */
    public boolean upcomingAt(Instant now) {
        if (schedule.startAt().toInstant().isAfter(now)) {
            return true;
        }
        if (occurrences.anyWithin(now.atOffset(ZoneOffset.UTC), null)) {
            return true;
        }
        return lastMilestoneEnd().map(end -> end.isAfter(now)).orElse(false);
    }

    /** 지금 진행 중이거나 다음에 시작하는 회차의 시작. 그런 회차를 찾지 못하면 일정의 시작이다. */
    public Instant nextStartAt(Instant now) {
        return occurrences
                .firstWithin(now.atOffset(ZoneOffset.UTC), null)
                .map(occurrence -> occurrence.startAt().toInstant())
                .orElseGet(() -> schedule.startAt().toInstant());
    }

    /**
     * 마지막 회차가 끝나는 때. 끝없는 반복이면 비어 있다. 반복 일정은 반복이 끝나는 날의 회차가 그날 끝에 시작한다고 보고 회차 길이를
     * 더한다 — 실제보다 이르지 않은 쪽으로 센다. 옮긴 회차가 그보다 늦게 끝나면 그 끝이다.
     */
    public Optional<Instant> lastEndAfter(Instant now) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            OffsetDateTime end = schedule.endAt() == null ? schedule.startAt() : schedule.endAt();
            Instant last = end.toInstant();
            Instant milestone = lastMilestoneEnd().orElse(last);
            return Optional.of(milestone.isAfter(last) ? milestone : last);
        }
        if (schedule.recurrenceEndAt() == null) {
            return Optional.empty();
        }
        ZoneId zone = occurrences.zone();
        Instant bound = schedule.recurrenceEndAt()
                .atZoneSameInstant(zone)
                .toLocalDate()
                .plusDays(1)
                .atStartOfDay(zone)
                .toInstant()
                .plus(occurrences.length());
        Instant moved = occurrences.within(now.atOffset(ZoneOffset.UTC), null).stream()
                .map(TeamScheduleSpan::endOf)
                .max(Instant::compareTo)
                .orElse(bound);
        return Optional.of(moved.isAfter(bound) ? moved : bound);
    }

    /** 며칠째 기념일의 마지막 회차 날이 끝나는 때. 며칠째 기념일이 아니면 비어 있다. */
    private Optional<Instant> lastMilestoneEnd() {
        if (schedule.recurrence() != ScheduleRecurrence.NONE
                || schedule.milestoneDays().isEmpty()) {
            return Optional.empty();
        }
        ZoneId zone = schedule.timezone();
        int last = Collections.max(schedule.milestoneDays());
        return Optional.of(schedule.startAt()
                .atZoneSameInstant(zone)
                .toLocalDate()
                .plusDays(last + 1L)
                .atStartOfDay(zone)
                .toInstant());
    }

    private static Instant endOf(ScheduleOccurrence occurrence) {
        return (occurrence.endAt() == null ? occurrence.startAt() : occurrence.endAt()).toInstant();
    }
}
