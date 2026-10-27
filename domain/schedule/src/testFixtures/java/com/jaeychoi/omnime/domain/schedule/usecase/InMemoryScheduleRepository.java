package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 테스트 전용 인메모리 구현.
 *
 * <p>실제 어댑터({@code infrastructure:persistence})가 SQL로 지켜야 할 계약 — 소유자 일치, {@code
 * startAt ASC, id ASC} 정렬, 커서 튜플 비교, {@code limit+1}로 다음 페이지 존재 여부 판단, {@code
 * COALESCE(endAt, startAt)}로 진행/겹침 판정, 반복 계열의 기간 포함 판정 — 을 그대로 흉내낸다.
 */
public final class InMemoryScheduleRepository implements ScheduleRepository, JoinedScheduleQueries, DeletedSchedules {

    @Override
    public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        return stored.values().stream()
                .filter(schedule ->
                        ids.contains(schedule.id()) && schedule.userId().equals(userId))
                .toList();
    }

    private final Set<UUID> completed = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Schedule> stored = new ConcurrentHashMap<>();

    /** 지움 표시가 있는 일정 — 실제 어댑터처럼 어느 읽기에도 나오지 않고, {@link #restore}로 같은 모습 그대로 돌아온다. */
    private final Map<UUID, Deleted> deleted = new ConcurrentHashMap<>();

    private record Deleted(Schedule schedule, ScheduleDeletion deletion, Instant at) {}

    private final List<Schedule> saved = new ArrayList<>();

    /** 계열 저장을 따라가는 일({@link #followUpdatesWith}). */
    private BiConsumer<Schedule, Schedule> afterUpdate = (before, after) -> {};

    /**
     * 코드가 저장한 일정을 저장한 차례대로. 같은 일정을 두 번 저장하면 두 번 들어간다 — 무엇이 언제
     * 저장됐는지가 곧 확인 대상인 테스트가 있어서다. {@link #given}으로 미리 심어 둔 것은 여기 없다.
     */
    public List<Schedule> saved() {
        return List.copyOf(saved);
    }

    /** 가장 마지막에 저장된 일정. */
    public Schedule lastSaved() {
        return saved.getLast();
    }

    /** 이미 있던 일정으로 심는다. 테스트가 준비한 것과 코드가 저장한 것을 가르기 위해 기록에 남기지 않는다. */
    public Schedule given(Schedule schedule) {
        stored.put(schedule.id(), schedule);
        return schedule;
    }

    /**
     * 완료 기록은 이 대역이 들고 있지 않다. 테스트가 {@link #markCompleted}로 알려 준 일정만 끝난 것으로
     * 본다 — 실제 어댑터의 {@code NOT EXISTS}와 같은 뜻이다.
     */
    @Override
    public List<Schedule> findOverdue(
            UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        return overdue(ownedBy(userId).and(inCategories(categoryIds)), since, asOf)
                .limit(limit)
                .toList();
    }

    @Override
    public long countOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf) {
        return overdue(ownedBy(userId).and(inCategories(categoryIds)), since, asOf)
                .count();
    }

    /** 테스트에서 "이 일정은 체크됐다"고 알린다. */
    public void markCompleted(UUID scheduleId) {
        completed.add(scheduleId);
    }

    private static Predicate<Schedule> inCategories(Set<UUID> categoryIds) {
        return schedule -> schedule.categoryId() != null && categoryIds.contains(schedule.categoryId());
    }

    private Stream<Schedule> overdue(Predicate<Schedule> scope, OffsetDateTime since, OffsetDateTime asOf) {
        return stored.values().stream()
                .filter(scope)
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                .filter(schedule -> schedule.recurrence() == ScheduleRecurrence.NONE)
                .filter(schedule -> deadlineOf(schedule).isBefore(asOf))
                .filter(schedule -> !deadlineOf(schedule).isBefore(since))
                .filter(schedule -> !completed.contains(schedule.id()))
                .sorted(Comparator.comparing(InMemoryScheduleRepository::deadlineOf)
                        .reversed());
    }

    private static OffsetDateTime deadlineOf(Schedule schedule) {
        return schedule.endAt() == null ? schedule.startAt() : schedule.endAt();
    }

    @Override
    public List<Schedule> findAllByCategoryId(UUID userId, UUID categoryId) {
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                .filter(schedule -> categoryId.equals(schedule.categoryId()))
                .sorted(Comparator.comparing(Schedule::startAt))
                .toList();
    }

    @Override
    public Map<UUID, Long> countActiveByCategoryId(UUID userId) {
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                .filter(schedule -> schedule.categoryId() != null)
                .collect(Collectors.groupingBy(Schedule::categoryId, Collectors.counting()));
    }

    @Override
    public Schedule save(Schedule schedule) {
        stored.put(schedule.id(), schedule);
        saved.add(schedule);
        return schedule;
    }

    /** 소유자를 가리지 않는 조회. 공유 대역이 "이 일정의 소유자가 누구인가"를 물을 때 쓴다. */
    public Optional<Schedule> findById(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Optional<Schedule> findByIdAndUserId(UUID id, UUID userId) {
        return Optional.ofNullable(stored.get(id))
                .filter(schedule -> schedule.userId().equals(userId));
    }

    /** 실제 어댑터는 유니크 인덱스가 지키는 조회다. 여기서는 같은 조건을 훑어 흉내낸다. */
    @Override
    public Optional<Schedule> findByExternalCalendar(UUID userId, ExternalCalendarLink link) {
        if (!link.isPresent()) {
            return Optional.empty();
        }
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .filter(schedule -> link.sameEventAs(schedule.externalCalendar()))
                .findFirst();
    }

    @Override
    public Optional<Schedule> findImported(UUID userId, String platform, String externalId) {
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .filter(Schedule::isReadOnly)
                .filter(schedule -> platform.equals(schedule.origin().platform()))
                .filter(schedule -> externalId.equals(schedule.origin().externalMessageId()))
                .findFirst();
    }

    @Override
    public int deleteAllImported(UUID userId, String platform) {
        List<UUID> doomed = stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .filter(Schedule::isReadOnly)
                .filter(schedule -> platform.equals(schedule.origin().platform()))
                .map(Schedule::id)
                .toList();
        doomed.forEach(id -> deleteById(id, ScheduleDeletion.by(userId, ScheduleDeletedVia.SYNC)));
        return doomed.size();
    }

    /**
     * 실제 어댑터는 이 일을 한 트랜잭션 안에서 하고 그 사이 남이 고쳤으면 진다. 인메모리에는 겨룰
     * 상대가 없으므로 읽고 고쳐 저장하는 것까지만 흉내낸다 — 여기서 확인할 수 있는 것은 소유자
     * 확인과 "없으면 빈 값"이고, 경합 자체는 실제 DB를 띄우는 E2E가 본다.
     */
    @Override
    public Optional<Schedule> update(UUID id, UUID userId, UnaryOperator<Schedule> mutation) {
        return findByIdAndUserId(id, userId).map(current -> {
            Schedule updated = save(mutation.apply(current));
            afterUpdate.accept(current, updated);
            return updated;
        });
    }

    /**
     * 계열 저장을 따라가는 일(회차 예외 정리). 실제 어댑터는 저장과 같은 트랜잭션에서 한다. 기본은 아무것도 하지 않는다 — 시험이
     * {@code InMemoryScheduleOccurrenceOverrides#reconcile}을 걸면 그대로 따라간다.
     */
    public void followUpdatesWith(BiConsumer<Schedule, Schedule> follower) {
        this.afterUpdate = follower;
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit) {
        return fromAnchor(ownedBy(userId), anchor, limit);
    }

    private CursorPage<Schedule> fromAnchor(Predicate<Schedule> scope, OffsetDateTime anchor, int limit) {
        List<Schedule> sorted = sorted(scope).stream()
                .filter(schedule -> notEndedBefore(schedule, anchor))
                .toList();
        return slice(sorted, limit, anchor, Optional.empty());
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit) {
        return afterCursor(ownedBy(userId), cursor, limit);
    }

    private CursorPage<Schedule> afterCursor(Predicate<Schedule> scope, ScheduleCursor cursor, int limit) {
        List<Schedule> sorted = sorted(scope).stream()
                .filter(schedule -> notEndedBefore(schedule, cursor.anchor()))
                .filter(schedule -> isAfterCursor(schedule, cursor))
                .toList();
        return slice(sorted, limit, cursor.anchor(), Optional.empty());
    }

    @Override
    public List<Schedule> findCountingDaysStartedBefore(UUID userId, OffsetDateTime to) {
        return countingDaysStartedBefore(ownedBy(userId), to);
    }

    private List<Schedule> countingDaysStartedBefore(Predicate<Schedule> scope, OffsetDateTime to) {
        return sorted(scope).stream()
                .filter(schedule ->
                        schedule.recurrence() == com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE)
                .filter(schedule -> !schedule.milestoneDays().isEmpty())
                .filter(schedule -> schedule.startAt().isBefore(to))
                .toList();
    }

    @Override
    public List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        return overlapping(ownedBy(userId), from, to);
    }

    private List<Schedule> overlapping(Predicate<Schedule> scope, OffsetDateTime from, OffsetDateTime to) {
        return sorted(scope).stream()
                .filter(schedule -> overlaps(schedule, from, to)
                        || seriesReachesInto(schedule, from, to)
                        || anniversaryReachesBack(schedule, from))
                .toList();
    }

    /**
     * {@code recurrence <> NONE AND anniversarySinceYear IS NOT NULL AND (recurrenceEndAt IS NULL OR
     * recurrenceEndAt >= from)} — 처음 해를 적은 매년 기념일은 등록한 날보다 앞선 기간에도 돈다.
     */
    private static boolean anniversaryReachesBack(Schedule schedule, OffsetDateTime from) {
        return schedule.recurrence() != ScheduleRecurrence.NONE
                && schedule.anniversarySinceYear() != null
                && (schedule.recurrenceEndAt() == null
                        || !schedule.recurrenceEndAt().isBefore(from));
    }

    /** 조건은 전부 선택이고 없으면 붙지 않는다. 남길 것은 앵커와의 거리가 정한다. */
    @Override
    public List<ScheduleTargetView> findTargetCandidates(UUID userId, ScheduleTargetQuery query) {
        return sortedForUser(userId).stream()
                .filter(schedule -> !schedule.isReadOnly())
                .filter(schedule -> query.from() == null
                        || schedule.startAt().isAfter(query.from())
                        || seriesReachesInto(schedule, query.from(), query.from()))
                .filter(schedule -> query.to() == null || schedule.startAt().isBefore(query.to()))
                .filter(schedule -> query.location() == null
                        || (schedule.location() != null
                                && schedule.location()
                                        .toLowerCase(java.util.Locale.ROOT)
                                        .contains(query.location().toLowerCase(java.util.Locale.ROOT))))
                .filter(schedule -> query.allDay() == null || schedule.allDay() == query.allDay())
                .filter(schedule -> query.onlyCategoryIds().isEmpty()
                        || (schedule.categoryId() != null
                                && query.onlyCategoryIds().contains(schedule.categoryId())))
                .filter(schedule -> schedule.categoryId() == null
                        || !query.exceptCategoryIds().contains(schedule.categoryId()))
                // 기간을 말했으면 반복 계열은 그 안에 회차가 있을 때만 남는다.
                .filter(schedule -> query.from() == null
                        || query.to() == null
                        || schedule.recurrence() == com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE
                        || com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences.of(
                                        schedule, query.zone() == null ? schedule.timezone() : query.zone())
                                .anyWithin(query.from(), query.to()))
                .sorted(java.util.Comparator.comparingLong(schedule ->
                        Math.abs(java.time.temporal.ChronoUnit.MINUTES.between(query.anchor(), schedule.startAt()))))
                .limit(query.limit())
                .map(schedule -> new ScheduleTargetView(
                        schedule.id(),
                        schedule.title(),
                        schedule.description(),
                        schedule.startAt(),
                        schedule.endAt(),
                        schedule.allDay(),
                        schedule.categoryId(),
                        null,
                        null,
                        schedule.recurrence() != com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE))
                .toList();
    }

    @Override
    public CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
        return searchPage(ownedBy(userId).and(inCategory(criteria.categoryId())), criteria, anchor, null, limit);
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
        return searchPage(
                ownedBy(userId).and(inCategory(criteria.categoryId())), criteria, cursor.anchor(), cursor, limit);
    }

    @Override
    public void deleteById(UUID id, ScheduleDeletion deletion) {
        Schedule removed = stored.remove(id);
        if (removed != null) {
            deleted.put(id, new Deleted(removed, deletion, Instant.now()));
        }
    }

    @Override
    public List<Schedule> reviveSyncDeleted(UUID userId, Collection<ExternalCalendarLink> links) {
        return reviveWhere(userId, schedule -> links.stream()
                        .anyMatch(link -> link.sameEventAs(schedule.externalCalendar())))
                .toList();
    }

    @Override
    public Optional<Schedule> reviveImported(UUID userId, String platform, String externalId) {
        return reviveWhere(
                        userId,
                        schedule -> schedule.isReadOnly()
                                && platform.equals(schedule.origin().platform())
                                && externalId.equals(schedule.origin().externalMessageId()))
                .findFirst();
    }

    /** 동기화가 지운 그 사람의 일정 중 맞는 것을 되살린다. 짝은 지울 때 그대로 남는다(실제 어댑터와 같다). */
    private Stream<Schedule> reviveWhere(UUID userId, Predicate<Schedule> matches) {
        List<Deleted> found = deleted.values().stream()
                .filter(entry -> entry.schedule().userId().equals(userId))
                .filter(entry -> entry.deletion().via() == ScheduleDeletedVia.SYNC)
                .filter(entry -> matches.test(entry.schedule()))
                .toList();
        found.forEach(entry -> {
            deleted.remove(entry.schedule().id());
            stored.put(entry.schedule().id(), entry.schedule());
        });
        return found.stream().map(Deleted::schedule);
    }

    /** 그 일정에 남긴 지움 표식. 지우지 않았으면 비어 있다. */
    public Optional<ScheduleDeletion> deletionOf(UUID id) {
        return Optional.ofNullable(deleted.get(id)).map(Deleted::deletion);
    }

    @Override
    public List<DeletedSchedule> recentOf(UUID ownerId, Instant since, int limit) {
        return deleted.values().stream()
                .filter(entry -> entry.schedule().userId().equals(ownerId))
                .filter(entry -> entry.deletion().via().restorable())
                .filter(entry -> entry.at().isAfter(since))
                .sorted(Comparator.comparing(Deleted::at).reversed())
                .limit(limit)
                .map(InMemoryScheduleRepository::view)
                .toList();
    }

    @Override
    public Optional<DeletedSchedule> find(UUID ownerId, UUID scheduleId) {
        return Optional.ofNullable(deleted.get(scheduleId))
                .filter(entry -> entry.schedule().userId().equals(ownerId))
                .filter(entry -> entry.deletion().via().restorable())
                .map(InMemoryScheduleRepository::view);
    }

    @Override
    public RestoreOutcome restore(UUID ownerId, UUID scheduleId) {
        if (find(ownerId, scheduleId).isPresent()) {
            stored.put(scheduleId, deleted.remove(scheduleId).schedule());
            return RestoreOutcome.RESTORED;
        }
        return Optional.ofNullable(stored.get(scheduleId))
                        .filter(schedule -> schedule.userId().equals(ownerId))
                        .isPresent()
                ? RestoreOutcome.RESTORED
                : RestoreOutcome.NOT_FOUND;
    }

    private static DeletedSchedule view(Deleted entry) {
        Schedule schedule = entry.schedule();
        return new DeletedSchedule(
                schedule.id(),
                schedule.userId(),
                schedule.title(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.location(),
                schedule.recurrence() != ScheduleRecurrence.NONE,
                entry.at(),
                entry.deletion().via(),
                false);
    }

    private CursorPage<Schedule> searchPage(
            Predicate<Schedule> scope,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            ScheduleCursor cursor,
            int limit) {
        return searchPage(scope, Map.of(), criteria, anchor, cursor, limit);
    }

    /** 가린 칸(메모·장소)에서는 찾지 않는다 — 실제 저장소와 같다. */
    private CursorPage<Schedule> searchPage(
            Predicate<Schedule> scope,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            ScheduleCursor cursor,
            int limit) {
        boolean ascending = criteria.period() == SchedulePeriod.UPCOMING;
        Comparator<Schedule> order = Comparator.comparing(Schedule::startAt).thenComparing(Schedule::id);
        List<Schedule> matched = stored.values().stream()
                .filter(scope)
                .filter(schedule -> matchesText(
                        hidden.getOrDefault(schedule.id(), HiddenFields.none()).applyTo(schedule), criteria.text()))
                .filter(schedule -> matchesPeriod(schedule, criteria.period(), anchor))
                .toList();
        List<Schedule> page = matched.stream()
                .filter(schedule -> cursor == null || isBeyondCursor(schedule, cursor, ascending))
                .sorted(ascending ? order : order.reversed())
                .toList();
        // 개수는 커서를 적용하기 전의 전체 일치 집합이고, 첫 페이지에서만 싣는다.
        Optional<Long> totalElements = cursor == null ? Optional.of((long) matched.size()) : Optional.empty();
        return slice(page, limit, anchor, totalElements);
    }

    /** 제목·장소·설명 중 하나에 부분 일치. 대소문자를 가리지 않고 {@code %}/{@code _}도 그냥 문자다. */
    private static boolean matchesText(Schedule schedule, String text) {
        if (text == null) {
            return true;
        }
        String needle = text.toLowerCase(Locale.ROOT);
        return contains(schedule.title(), needle)
                || contains(schedule.location(), needle)
                || contains(schedule.description(), needle);
    }

    private static boolean contains(String field, String needle) {
        return field != null && field.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static Predicate<Schedule> inCategory(UUID categoryId) {
        return schedule -> categoryId == null || categoryId.equals(schedule.categoryId());
    }

    /**
     * 반복 계열은 {@code startAt}이 첫 회차의 시각일 뿐이라 계열이 끝났는지로 판정한다.
     * {@code UPCOMING}과 {@code PAST}는 서로의 여집합이다.
     */
    private static boolean matchesPeriod(Schedule schedule, SchedulePeriod period, OffsetDateTime anchor) {
        if (period == SchedulePeriod.ALL) {
            return true;
        }
        boolean upcoming = !effectiveEnd(schedule).isBefore(anchor) || seriesStillRuns(schedule, anchor);
        return period == SchedulePeriod.UPCOMING ? upcoming : !upcoming;
    }

    private static boolean seriesStillRuns(Schedule schedule, OffsetDateTime anchor) {
        return schedule.recurrence() != ScheduleRecurrence.NONE
                && (schedule.recurrenceEndAt() == null
                        || !schedule.recurrenceEndAt().isBefore(anchor));
    }

    private static boolean isBeyondCursor(Schedule schedule, ScheduleCursor cursor, boolean ascending) {
        int comparison = schedule.startAt().compareTo(cursor.startAt());
        if (comparison == 0) {
            comparison = schedule.id().compareTo(cursor.id());
        }
        return ascending ? comparison > 0 : comparison < 0;
    }

    private List<Schedule> sortedForUser(UUID userId) {
        return sorted(ownedBy(userId));
    }

    private static Predicate<Schedule> ownedBy(UUID userId) {
        return schedule -> schedule.userId().equals(userId);
    }

    private static Predicate<Schedule> among(Collection<UUID> ids) {
        return schedule -> ids.contains(schedule.id());
    }

    private List<Schedule> sorted(Predicate<Schedule> scope) {
        return stored.values().stream()
                .filter(scope)
                .sorted(Comparator.comparing(Schedule::startAt).thenComparing(Schedule::id))
                .toList();
    }

    /** {@code COALESCE(endAt, startAt) > anchor} — 아직 끝나지 않은(진행 중이거나 미래) 일정이다. */
    private static boolean notEndedBefore(Schedule schedule, OffsetDateTime anchor) {
        return effectiveEnd(schedule).isAfter(anchor);
    }

    /**
     * {@code startAt < to AND (startAt >= from OR COALESCE(endAt, startAt) > from)} — 기간과 겹치는
     * 일정이다.
     *
     * <p><b>{@code startAt >= from}이 따로 있는 이유는 길이가 0인 일정 때문이다.</b> 끝을 적지 않은
     * 일정은 {@code COALESCE(endAt, startAt) == startAt}이라 끝이 {@code from}보다 뒤가 아니고, 종일
     * 일정은 그 날 00:00에서 시작한다. 겹침을 끝으로만 보면 "그 날 하루"를 정확히 요청했을 때
     * {@code startAt == from}이 되어 <b>그 날의 종일 일정이 전부 빠진다.</b>
     */
    private static boolean overlaps(Schedule schedule, OffsetDateTime from, OffsetDateTime to) {
        if (!schedule.startAt().isBefore(to)) {
            return false;
        }
        return !schedule.startAt().isBefore(from) || effectiveEnd(schedule).isAfter(from);
    }

    /**
     * {@code recurrence <> NONE AND startAt < to AND (recurrenceEndAt IS NULL OR recurrenceEndAt >=
     * from)} — 아직 끝나지 않은 반복 계열이다. 기간은 {@code [from, to)}이므로 {@code to}에 시작하는
     * 계열은 다음 기간의 것이다.
     */
    private static boolean seriesReachesInto(Schedule schedule, OffsetDateTime from, OffsetDateTime to) {
        return schedule.recurrence() != ScheduleRecurrence.NONE
                && schedule.startAt().isBefore(to)
                && (schedule.recurrenceEndAt() == null
                        || !schedule.recurrenceEndAt().isBefore(from));
    }

    private static OffsetDateTime effectiveEnd(Schedule schedule) {
        return schedule.endAt() != null ? schedule.endAt() : schedule.startAt();
    }

    private static boolean isAfterCursor(Schedule schedule, ScheduleCursor cursor) {
        int comparison = schedule.startAt().compareTo(cursor.startAt());
        if (comparison != 0) {
            return comparison > 0;
        }
        return schedule.id().compareTo(cursor.id()) > 0;
    }

    private static CursorPage<Schedule> slice(
            List<Schedule> sorted, int limit, OffsetDateTime anchor, Optional<Long> totalElements) {
        boolean hasNext = sorted.size() > limit;
        List<Schedule> content = new ArrayList<>(hasNext ? sorted.subList(0, limit) : sorted);
        String nextCursor = hasNext
                ? new ScheduleCursor(
                                anchor,
                                content.get(content.size() - 1).startAt(),
                                content.get(content.size() - 1).id())
                        .encode()
                : null;
        return new CursorPage<>(content, nextCursor, hasNext, totalElements);
    }

    @Override
    public Map<UUID, UUID> findIdsByInterpretationIds(UUID userId, Collection<UUID> interpretationIds) {
        return stored.values().stream()
                .filter(schedule -> schedule.userId().equals(userId) && schedule.interpretationId() != null)
                .filter(schedule -> interpretationIds.contains(schedule.interpretationId()))
                .collect(java.util.stream.Collectors.toMap(
                        Schedule::interpretationId, Schedule::id, (first, second) -> first));
    }

    // 함께하는 일정(JoinedScheduleQueries). 조건은 위와 같고 거르는 자리만 일정 id다. 카테고리는 보지 않는다.

    @Override
    public List<Schedule> findAllByIdIn(Collection<UUID> ids) {
        return ids.stream().map(stored::get).filter(java.util.Objects::nonNull).toList();
    }

    @Override
    public List<Schedule> findOverlapping(Collection<UUID> ids, OffsetDateTime from, OffsetDateTime to) {
        return overlapping(among(ids), from, to);
    }

    @Override
    public List<Schedule> findCountingDaysStartedBefore(Collection<UUID> ids, OffsetDateTime to) {
        return countingDaysStartedBefore(among(ids), to);
    }

    @Override
    public List<Schedule> findOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        return overdue(among(ids), since, asOf).limit(limit).toList();
    }

    @Override
    public long countOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf) {
        return overdue(among(ids), since, asOf).count();
    }

    @Override
    public CursorPage<Schedule> findFromAnchor(Collection<UUID> ids, OffsetDateTime anchor, int limit) {
        return fromAnchor(among(ids), anchor, limit);
    }

    @Override
    public CursorPage<Schedule> findAfterCursor(Collection<UUID> ids, ScheduleCursor cursor, int limit) {
        return afterCursor(among(ids), cursor, limit);
    }

    @Override
    public CursorPage<Schedule> search(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            int limit) {
        return searchPage(among(ids), hidden, criteria, anchor, null, limit);
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            ScheduleCursor cursor,
            int limit) {
        return searchPage(among(ids), hidden, criteria, cursor.anchor(), cursor, limit);
    }
}
