package com.jaeychoi.omnime.infrastructure.persistence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.CursorPage;
import com.jaeychoi.omnime.domain.schedule.Schedule;
import com.jaeychoi.omnime.domain.schedule.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.ScheduleRepository;

final class JpaScheduleRepository implements ScheduleRepository {

    private final ScheduleJpaRepository schedules;
    private final ScheduleReminderJpaRepository reminders;
    private final TransactionTemplate transactionTemplate;

    JpaScheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            TransactionTemplate transactionTemplate) {
        this.schedules = schedules;
        this.reminders = reminders;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public Schedule save(Schedule schedule) {
        // 일정과 알림 목록은 함께 저장돼야 한다. 알림만 반영되고 일정이 실패한(또는 그 반대) 상태를
        // 만들지 않는다. 삭제를 벌크 쿼리로 먼저 실행한 뒤 새 알림을 insert해 유니크 제약 충돌을 피한다.
        return transactionTemplate.execute(status -> {
            ScheduleEntity saved = schedules.saveAndFlush(ScheduleEntity.from(schedule));
            reminders.deleteByScheduleId(saved.id());
            List<ScheduleReminderEntity> newReminders = schedule.reminderMinutesBeforeList().stream()
                    .map(minutesBefore -> new ScheduleReminderEntity(saved.id(), minutesBefore))
                    .toList();
            reminders.saveAll(newReminders);
            return saved.toDomain(schedule.reminderMinutesBeforeList());
        });
    }

    @Override
    public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
        return schedules.findByIdAndUserId(id, userId).map(this::toDomainWithReminders);
    }

    @Override
    public CursorPage<Schedule> findFromStart(UUID userId, OffsetDateTime from, int limit) {
        List<ScheduleEntity> fetched = schedules.findFromStart(userId, from, Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        List<ScheduleEntity> fetched =
                schedules.findAfterCursor(userId, cursor.startAt(), cursor.id(), Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit);
    }

    @Override
    public void deleteById(UUID id) {
        // schedule_reminders.schedule_id는 ON DELETE CASCADE라 별도로 지울 필요가 없다(V9).
        schedules.deleteById(id);
    }

    private CursorPage<Schedule> toCursorPage(List<ScheduleEntity> fetched, int limit) {
        boolean hasNext = fetched.size() > limit;
        List<ScheduleEntity> pageEntities = hasNext ? fetched.subList(0, limit) : fetched;

        Map<UUID, List<Integer>> remindersByScheduleId =
                reminders
                        .findByScheduleIdIn(
                                pageEntities.stream().map(ScheduleEntity::id).toList())
                        .stream()
                        .collect(Collectors.groupingBy(
                                ScheduleReminderEntity::scheduleId,
                                Collectors.mapping(ScheduleReminderEntity::minutesBefore, Collectors.toList())));

        List<Schedule> content = pageEntities.stream()
                .map(entity -> entity.toDomain(remindersByScheduleId.getOrDefault(entity.id(), List.of())))
                .toList();

        String nextCursor = hasNext
                ? new ScheduleCursor(
                                pageEntities.get(pageEntities.size() - 1).startAt(),
                                pageEntities.get(pageEntities.size() - 1).id())
                        .encode()
                : null;

        return new CursorPage<>(content, nextCursor, hasNext);
    }

    private Schedule toDomainWithReminders(ScheduleEntity entity) {
        List<Integer> minutesBeforeList = reminders.findByScheduleId(entity.id()).stream()
                .map(ScheduleReminderEntity::minutesBefore)
                .toList();
        return entity.toDomain(minutesBeforeList);
    }
}
