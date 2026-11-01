package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;

import lombok.RequiredArgsConstructor;

/**
 * 회차 예외의 JPA 어댑터. 계열 저장소({@link JpaScheduleRepository})도 이것을 불러 계열을 저장하는 트랜잭션 안에서 예외를
 * 새 규칙에 맞춰 정리하고({@link #follow}), 대상 찾기에서 계열의 예외를 읽는다.
 */
@RequiredArgsConstructor
final class JpaScheduleOccurrenceOverrides
        implements ScheduleOccurrenceOverrides, JpaScheduleRepository.SeriesOverrides {

    private final ScheduleOccurrenceOverrideJpaRepository overrides;
    private final ScheduleJpaRepository schedules;
    private final ScheduleReminderJpaRepository reminders;
    private final TransactionTemplate transactionTemplate;

    @Override
    public Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<OccurrenceOverride>> grouped = overrides.findAllOf(scheduleIds).stream()
                .collect(Collectors.groupingBy(
                        ScheduleOccurrenceOverrideEntity::scheduleId,
                        LinkedHashMap::new,
                        Collectors.mapping(ScheduleOccurrenceOverrideEntity::toDomain, Collectors.toList())));
        Map<UUID, OccurrenceOverrides> found = new LinkedHashMap<>();
        grouped.forEach((scheduleId, list) -> found.put(scheduleId, OccurrenceOverrides.of(list)));
        return found;
    }

    /**
     * 읽기·정하기·쓰기와 부모 일정의 버전 올리기가 한 트랜잭션이다. 버전은 <b>읽은 값일 때만</b> 올린다 — 그 사이 계열이나
     * 다른 회차가 먼저 고쳐졌으면 0행이 되고, 낙관적 잠금 실패로 올려 되돌린다.
     */
    @Override
    public Optional<Written> write(UUID scheduleId, UUID userId, LocalDate date, Revision revision) {
        return Optional.ofNullable(transactionTemplate.execute(status -> {
            ScheduleEntity parent =
                    schedules.findByIdAndUserId(scheduleId, userId).orElse(null);
            if (parent == null) {
                return null;
            }
            long readVersion = parent.version();
            Schedule schedule = parent.toDomain(
                    reminderMinutesOf(scheduleId),
                    schedules
                            .shiftSides(java.util.List.of(scheduleId))
                            .getOrDefault(scheduleId, ScheduleShiftSides.Side.NONE),
                    schedules
                            .basesOf(java.util.List.of(scheduleId))
                            .getOrDefault(scheduleId, ScheduleBaseSides.Base.NONE));
            OccurrenceOverrides current = of(scheduleId);
            Optional<OccurrenceOverride> previous = current.on(date);
            Optional<OccurrenceOverride> next = revision.next(schedule, current);
            if (OccurrenceOverride.same(next, previous)) {
                return new Written(schedule, previous, current);
            }
            store(scheduleId, date, next);
            if (schedules.bumpVersion(scheduleId, userId, readVersion) == 0) {
                throw new ObjectOptimisticLockingFailureException(ScheduleEntity.class, scheduleId);
            }
            return new Written(schedule, previous, current.replacing(date, next));
        }));
    }

    /**
     * 계열이 {@code before}에서 {@code after}로 저장될 때 예외를 새 규칙에 맞춘다. 부르는 쪽(계열 저장)의 트랜잭션 안에서
     * 돈다. 회차를 정하는 칸이 그대로면 예외를 읽지도 않는다. 날은 사용자 프로필의 시간대로 센다 — 예외의 키가 그 날이다.
     */
    @Override
    public void follow(UUID userId, Schedule before, Schedule after) {
        if (OccurrenceOverrides.sameRule(before, after)) {
            return;
        }
        OccurrenceOverrides current = of(after.id());
        if (current.isEmpty()) {
            return;
        }
        OccurrenceOverrides next = current.reconciled(before, after, zoneOf(userId, after));
        // 계열을 날짜째 옮기면 예외의 키가 바뀐다(OccurrenceOverrides#seriesDayShift). 없어진 키를 먼저 지우고 새 키를 쓴다 —
        // 월·수를 수·금으로 옮기면 수요일 키가 지워질 것과 새로 쓸 것 둘 다다.
        for (OccurrenceOverride override : current.all()) {
            if (next.on(override.date()).isEmpty()) {
                store(after.id(), override.date(), Optional.empty());
            }
        }
        for (OccurrenceOverride override : next.all()) {
            if (!OccurrenceOverride.same(current.on(override.date()), Optional.of(override))) {
                store(after.id(), override.date(), Optional.of(override));
            }
        }
    }

    /** 예외 키를 세는 시간대. 프로필이 없거나 읽을 수 없으면 일정 자신의 시간대다. */
    ZoneId zoneOf(UUID userId, Schedule schedule) {
        return schedules
                .findUserTimezone(userId)
                .flatMap(JpaScheduleOccurrenceOverrides::parseZone)
                .orElse(schedule.timezone());
    }

    private static Optional<ZoneId> parseZone(String zone) {
        try {
            return Optional.of(ZoneId.of(zone));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    private void store(UUID scheduleId, LocalDate date, Optional<OccurrenceOverride> next) {
        if (next.isEmpty()) {
            overrides.deleteRow(scheduleId, date);
            return;
        }
        Optional<ScheduleOccurrenceOverrideEntity> existing =
                overrides.findById(new ScheduleOccurrenceOverrideEntity.Key(scheduleId, date));
        if (existing.isPresent()) {
            existing.get().apply(next.get());
            overrides.saveAndFlush(existing.get());
        } else {
            overrides.saveAndFlush(ScheduleOccurrenceOverrideEntity.of(scheduleId, next.get()));
        }
    }

    private List<Integer> reminderMinutesOf(UUID scheduleId) {
        return reminders.findByScheduleId(scheduleId).stream()
                .map(ScheduleReminderEntity::minutesBefore)
                .toList();
    }
}
