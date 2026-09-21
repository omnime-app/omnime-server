package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaScheduleRepository implements ScheduleRepository {

    private final ScheduleJpaRepository schedules;
    private final ScheduleReminderJpaRepository reminders;
    private final TransactionTemplate transactionTemplate;

    @Override
    public List<Schedule> findOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime asOf, int limit) {
        return schedules.findOverdue(userId, categoryIds, asOf, PageRequest.of(0, limit)).stream()
                .map(entity -> entity.toDomain(List.of()))
                .toList();
    }

    @Override
    public long countOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime asOf) {
        return schedules.countOverdue(userId, categoryIds, asOf);
    }

    @Override
    public List<Schedule> findAllByCategoryId(UUID userId, UUID categoryId) {
        return schedules.findAllByCategoryId(userId, categoryId).stream()
                .map(entity -> entity.toDomain(List.of()))
                .toList();
    }

    @Override
    public Map<UUID, Long> countActiveByCategoryId(UUID userId) {
        return schedules.countActiveByCategoryId(userId).stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
    }

    @Override
    public Schedule save(Schedule schedule) {
        // 일정과 알림 목록은 함께 저장돼야 한다. 알림만 반영되고 일정이 실패한(또는 그 반대) 상태를
        // 만들지 않는다.
        //
        // **있는 행이면 읽어서 얹는다.** 밖에서 만든 인스턴스를 그대로 merge하면 그 인스턴스의 버전
        // (언제나 0)이 실제 행의 버전과 부딪혀, 두 번째 저장부터 이유 없이 낙관적 잠금 실패가 난다.
        return transactionTemplate.execute(status -> {
            ScheduleEntity target = schedules.findById(schedule.id()).orElse(null);
            if (target == null) {
                target = schedules.saveAndFlush(ScheduleEntity.from(schedule));
            } else {
                target.apply(schedule);
                schedules.flush();
            }
            syncReminders(target.id(), schedule.reminderMinutesBeforeList());
            return target.toDomain(schedule.reminderMinutesBeforeList());
        });
    }

    /**
     * 읽기·적용·저장을 한 트랜잭션에서 한다. 여기서 읽은 엔티티는 <b>관리 중</b>이므로, 도메인이
     * 계산한 값을 그 인스턴스에 얹으면 Hibernate가 만드는 UPDATE에 {@code WHERE version = ?}가 함께
     * 붙는다. 그 사이 남이 같은 행을 고쳤으면 0행이 되고 낙관적 잠금 실패가 올라온다 — 조용히
     * 덮어쓰는 대신 진 쪽이 그 사실을 안다.
     *
     * <p>{@code @Transactional}이 아니라 {@link TransactionTemplate}인 것은 이 클래스의 나머지와 같은
     * 이유다. 이 어댑터는 스프링 프록시 뒤가 아니라 도메인 포트로 노출된다.
     */
    @Override
    public Optional<Schedule> update(UUID id, UUID userId, UnaryOperator<Schedule> mutation) {
        return Optional.ofNullable(transactionTemplate.execute(status -> {
            ScheduleEntity entity = schedules.findByIdAndUserId(id, userId).orElse(null);
            if (entity == null) {
                return null;
            }
            Schedule updated = mutation.apply(toDomainWithReminders(entity));
            entity.apply(updated);
            // 버전 충돌을 알림 반영보다 **먼저** 드러낸다. 뒤로 미루면 진 요청이 알림을 건드린 뒤에야
            // 되돌려지고, 롤백이 되기는 하지만 유니크 충돌이 먼저 터져 원인이 뒤바뀐다.
            schedules.flush();
            syncReminders(id, updated.reminderMinutesBeforeList());
            return updated;
        }));
    }

    /**
     * 알림 목록을 <b>맞춰 놓는다</b>. 통째로 지우고 다시 넣지 않는 이유는 그 형태가 아무 이유 없이
     * 경합을 만들기 때문이다 — 같은 알림을 두 기기가 동시에 켜면 두 트랜잭션이 각각 지우고 각각 넣어
     * {@code (schedule_id, minutes_before)} 유니크 제약에서 부딪힌다. 원하는 결과가 같은 두 요청이
     * 서로를 실패시킬 이유가 없다.
     *
     * <p>지우는 것은 빠질 것만, 넣는 것은 <b>없을 때만</b>이다. 둘 다 여러 번 실행해도 결과가 같다.
     */
    private void syncReminders(UUID scheduleId, List<Integer> minutesBeforeList) {
        Set<Integer> keep = Set.copyOf(minutesBeforeList);
        if (keep.isEmpty()) {
            reminders.deleteByScheduleId(scheduleId);
            return;
        }
        reminders.deleteByScheduleIdAndMinutesBeforeNotIn(scheduleId, keep);
        for (Integer minutesBefore : keep) {
            reminders.insertIfAbsent(UuidV7.generate(), scheduleId, minutesBefore);
        }
    }

    @Override
    public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
        return schedules.findByIdAndUserId(id, userId).map(this::toDomainWithReminders);
    }

    @Override
    public Optional<Schedule> findByExternalCalendar(UUID userId, ExternalCalendarLink link) {
        if (!link.isPresent()) {
            return Optional.empty();
        }
        return schedules
                .findByUserIdAndExternalCalendarProviderAndExternalCalendarEventId(
                        userId, link.provider(), link.eventId())
                .map(this::toDomainWithReminders);
    }

    @Override
    public Optional<Schedule> findImported(UUID userId, String platform, String externalId) {
        return schedules
                .findFirstByUserIdAndSourceAndSourcePlatformAndSourceExternalMessageId(
                        userId, ScheduleSource.IMPORTED.name(), platform, externalId)
                .map(this::toDomainWithReminders);
    }

    @Override
    public int deleteAllImported(UUID userId, String platform) {
        return schedules.deleteAllBySource(userId, ScheduleSource.IMPORTED.name(), platform);
    }

    @Override
    public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return schedules.findByIdInAndUserId(ids, userId).stream()
                .map(this::toDomainWithReminders)
                .toList();
    }

    @Override
    public Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Map.of();
        }
        return schedules.findIdsByInterpretationIds(userId, interpretationIds).stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> (UUID) row[1], (first, second) -> first));
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
        List<ScheduleEntity> fetched = schedules.findFromAnchor(userId, anchor, Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit, anchor, Optional.empty());
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        List<ScheduleEntity> fetched = schedules.findAfterCursor(
                userId, cursor.anchor(), cursor.startAt(), cursor.id(), Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit, cursor.anchor(), Optional.empty());
    }

    @Override
    public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        List<ScheduleEntity> fetched = schedules.findOverlapping(userId, from, to);
        Map<UUID, List<Integer>> remindersByScheduleId = remindersByScheduleId(fetched);
        return fetched.stream()
                .map(entity -> entity.toDomain(remindersByScheduleId.getOrDefault(entity.id(), List.of())))
                .toList();
    }

    /**
     * 앵커 앞뒤에서 각각 상한만큼 읽어 거리순으로 자른다.
     *
     * <p><b>거리 정렬을 SQL에 두지 않는 이유는 인덱스다.</b> {@code ORDER BY abs(start_at - anchor)}는
     * {@code (user_id, start_at)}를 쓰지 못한다. 두 방향으로 나눠 읽으면 인덱스를 그대로 타고, 합쳐서
     * 자르는 일은 최대 {@code 2 * limit}건에 대한 메모리 정렬이라 값싸다.
     *
     * <p><b>반복 계열은 거리를 0으로 친다.</b> 그 {@code startAt}은 첫 회차라 오래된 계열일수록 앵커에서
     * 멀어지는데, 계열이 살아 있다면 앵커 날짜에도 회차가 있다. 거리로 줄 세우면 정작 맞는 후보가
     * 상한에 밀려 잘린다.
     */
    @Override
    public List<ScheduleTargetView> findTargetCandidates(UUID userId, ScheduleTargetQuery query) {
        Pageable page = Pageable.ofSize(query.limit());
        String location = query.location() == null ? "" : query.location().toLowerCase(Locale.ROOT);
        boolean allDayUnset = query.allDay() == null;
        boolean allDay = Boolean.TRUE.equals(query.allDay());
        // **끈 조건의 자리에도 값을 넣는다.** null을 그대로 보내면 Postgres가 그 파라미터의 타입을
        // 알아내지 못해 준비 단계에서 쿼리가 통째로 죽는다. 깃발이 참이면 비교가 평가되지 않으므로
        // 무엇을 넣든 결과는 같고, 앵커는 언제나 있는 값이라 그 자리에 쓴다.
        boolean fromUnset = query.from() == null;
        boolean toUnset = query.to() == null;
        OffsetDateTime from = fromUnset ? query.anchor() : query.from();
        OffsetDateTime to = toUnset ? query.anchor() : query.to();

        List<ScheduleTargetRow> rows = new java.util.ArrayList<>(schedules.findTargetsAtOrAfter(
                userId, fromUnset, from, toUnset, to, location, allDayUnset, allDay, query.anchor(), page));
        rows.addAll(schedules.findTargetsBefore(
                userId, fromUnset, from, toUnset, to, location, allDayUnset, allDay, query.anchor(), page));

        return rows.stream()
                .sorted(java.util.Comparator.comparingLong(row -> distanceFrom(query.anchor(), row)))
                .limit(query.limit())
                .map(row -> new ScheduleTargetView(
                        row.id(),
                        row.title(),
                        row.description(),
                        row.startAt(),
                        row.sourcePlatform(),
                        row.sourceRoomId(),
                        row.recurring()))
                .toList();
    }

    private static long distanceFrom(OffsetDateTime anchor, ScheduleTargetRow row) {
        if (row.recurring() || row.startAt() == null) {
            return 0;
        }
        return Math.abs(java.time.temporal.ChronoUnit.MINUTES.between(anchor, row.startAt()));
    }

    @Override
    public CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
        long totalElements = schedules.countMatchingSearch(
                userId,
                needle(criteria),
                criteria.categoryId(),
                criteria.period().name(),
                anchor);
        return searchPage(userId, criteria, anchor, null, limit, Optional.of(totalElements));
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
        return searchPage(userId, criteria, cursor.anchor(), cursor, limit, Optional.empty());
    }

    /**
     * {@code UPCOMING}은 가까운 일정부터, 나머지는 최근 일정부터 읽는다. 정렬 방향이 다르면 커서 비교
     * 방향도 달라야 해서 쿼리를 둘로 나눠 둔다.
     *
     * <p>검색어는 여기서 소문자로 낮춘다. {@code LOWER()}가 걸린 컬럼과 같은 기준으로 비교해야 대소문자
     * 구분 없는 일치가 된다. {@code Locale.ROOT}로 낮추는 것은 터키어 로케일에서 {@code I}가 점 없는
     * {@code ı}로 내려가 Postgres의 {@code LOWER()}와 어긋나는 것을 막기 위해서다. 검색어 없음은
     * {@code null}이 아니라 빈 문자열로 넘긴다 — 이유는 {@link ScheduleJpaRepository#searchAscending}에
     * 적혀 있다.
     */
    private CursorPage<Schedule> searchPage(
            UUID userId,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            ScheduleCursor cursor,
            int limit,
            Optional<Long> totalElements) {
        String text = needle(criteria);
        String period = criteria.period().name();
        OffsetDateTime cursorStartAt = cursor == null ? null : cursor.startAt();
        UUID cursorId = cursor == null ? null : cursor.id();
        Pageable pageable = Pageable.ofSize(limit + 1);

        List<ScheduleEntity> fetched = criteria.period() == SchedulePeriod.UPCOMING
                ? schedules.searchAscending(
                        userId, text, criteria.categoryId(), period, anchor, cursorStartAt, cursorId, pageable)
                : schedules.searchDescending(
                        userId, text, criteria.categoryId(), period, anchor, cursorStartAt, cursorId, pageable);

        return toCursorPage(fetched, limit, anchor, totalElements);
    }

    private static String needle(ScheduleSearchCriteria criteria) {
        return criteria.text() == null ? "" : criteria.text().toLowerCase(Locale.ROOT);
    }

    @Override
    public void deleteById(UUID id) {
        // schedule_reminders.schedule_id는 ON DELETE CASCADE라 별도로 지울 필요가 없다(V9).
        // 이미 없는 행이면 0행이고, 그것을 실패로 만들지 않는 이유는 포트 쪽에 적어 뒀다.
        schedules.deleteRow(id);
    }

    private CursorPage<Schedule> toCursorPage(
            List<ScheduleEntity> fetched, int limit, OffsetDateTime anchor, Optional<Long> totalElements) {
        boolean hasNext = fetched.size() > limit;
        List<ScheduleEntity> pageEntities = hasNext ? fetched.subList(0, limit) : fetched;

        Map<UUID, List<Integer>> remindersByScheduleId = remindersByScheduleId(pageEntities);

        List<Schedule> content = pageEntities.stream()
                .map(entity -> entity.toDomain(remindersByScheduleId.getOrDefault(entity.id(), List.of())))
                .toList();

        String nextCursor = hasNext
                ? new ScheduleCursor(
                                anchor,
                                pageEntities.get(pageEntities.size() - 1).startAt(),
                                pageEntities.get(pageEntities.size() - 1).id())
                        .encode()
                : null;

        return new CursorPage<>(content, nextCursor, hasNext, totalElements);
    }

    private Map<UUID, List<Integer>> remindersByScheduleId(List<ScheduleEntity> entities) {
        return reminders
                .findByScheduleIdIn(entities.stream().map(ScheduleEntity::id).toList())
                .stream()
                .collect(Collectors.groupingBy(
                        ScheduleReminderEntity::scheduleId,
                        Collectors.mapping(ScheduleReminderEntity::minutesBefore, Collectors.toList())));
    }

    private Schedule toDomainWithReminders(ScheduleEntity entity) {
        List<Integer> minutesBeforeList = reminders.findByScheduleId(entity.id()).stream()
                .map(ScheduleReminderEntity::minutesBefore)
                .toList();
        return entity.toDomain(minutesBeforeList);
    }
}
