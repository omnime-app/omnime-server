package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.OffsetDateTime;
import java.util.ArrayList;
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

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.UuidV7;

final class JpaScheduleRepository implements ScheduleRepository {

    /**
     * 한 번에 풀어 보는 덩어리. <b>페이지 크기가 아니다</b> — 글자로 거르는 일이 SQL에서 여기로
     * 내려오면서, 페이지 하나를 채우려면 그보다 많이 읽어야 할 수 있다.
     */
    private static final int DECRYPT_CHUNK = 200;

    /**
     * 한 요청이 이어 읽는 덩어리 수의 상한. 없으면 하나도 걸리지 않는 검색이 그 사람의 일정을 끝까지
     * 훑는다. 상한에 닿으면 <b>지금까지 찾은 것과 커서를 돌려준다</b> — 다음 요청이 이어 읽으므로
     * 결과가 사라지지 않고, 사용자에게는 "더 보기"가 한 번 더 필요한 것으로 보인다.
     */
    private static final int MAX_CHUNKS = 25;

    private final ScheduleJpaRepository schedules;
    private final ScheduleReminderJpaRepository reminders;
    private final TransactionTemplate transactionTemplate;

    /**
     * 계열이 회차 예외와 얽히는 자리. 계열을 저장하며 예외를 새 규칙에 맞추고({@link #follow}), 대상 찾기에서 계열의 예외를
     * 읽는다. 예외를 모르는 시험 저장소는 {@link #NONE}이다.
     */
    interface SeriesOverrides {

        SeriesOverrides NONE = new SeriesOverrides() {
            @Override
            public Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds) {
                return Map.of();
            }

            @Override
            public void follow(UUID userId, Schedule before, Schedule after) {}
        };

        Map<UUID, OccurrenceOverrides> of(Collection<UUID> scheduleIds);

        /** 계열이 {@code before}에서 {@code after}로 저장되는 트랜잭션 안에서 부른다. */
        void follow(UUID userId, Schedule before, Schedule after);
    }

    /** 계열 저장을 따라가는 것들(회차 예외 정리). */
    private final SeriesOverrides seriesOverrides;

    /** 계열 저장을 따라가는 것이 없는 저장소(시험). */
    JpaScheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            TransactionTemplate transactionTemplate) {
        this(schedules, reminders, transactionTemplate, SeriesOverrides.NONE);
    }

    JpaScheduleRepository(
            ScheduleJpaRepository schedules,
            ScheduleReminderJpaRepository reminders,
            TransactionTemplate transactionTemplate,
            SeriesOverrides seriesOverrides) {
        this.schedules = schedules;
        this.reminders = reminders;
        this.transactionTemplate = transactionTemplate;
        this.seriesOverrides = seriesOverrides;
    }

    @Override
    public List<Schedule> findOverdue(
            UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        return withoutReminders(schedules.findOverdue(userId, categoryIds, since, asOf, PageRequest.of(0, limit)));
    }

    @Override
    public long countOverdue(UUID userId, Set<UUID> categoryIds, OffsetDateTime since, OffsetDateTime asOf) {
        return schedules.countOverdue(userId, categoryIds, since, asOf);
    }

    @Override
    public List<Schedule> findAllByCategoryId(UUID userId, UUID categoryId) {
        return withoutReminders(schedules.findAllByCategoryId(userId, categoryId));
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
        return ShiftDayConflict.translated(() -> transactionTemplate.execute(status -> {
            ScheduleEntity target = schedules.findById(schedule.id()).orElse(null);
            ScheduleShiftSides.Side side;
            ScheduleBaseSides.Base base;
            if (target == null) {
                target = schedules.saveAndFlush(ScheduleEntity.from(schedule));
                pairNewRow(target, schedule);
                schedules.insertOrigins(List.of(schedule));
                side = ScheduleShiftSides.Side.NONE;
                base = baseOfNew(schedule);
            } else {
                side = sideOf(target.id());
                base = baseOf(target.id());
                Schedule before = target.toDomain(List.of(), side, base);
                target.apply(schedule);
                schedules.flush();
                schedules.syncDevicePair(target.id(), schedule.userId(), schedule.externalCalendar());
                base = base.withPair(schedule.externalCalendar());
                // 종류 성격을 바꾸며 반복을 켜고 끄는 길(ScheduleCategoryTypeChangePlan)이 여기로 온다.
                seriesOverrides.follow(schedule.userId(), before, schedule);
            }
            ScheduleBaseSides.Anniversary anniversary =
                    schedules.syncAnniversary(target.id(), schedule.anniversarySinceYear(), schedule.milestoneDays());
            schedules.syncLunar(target.id(), schedule.lunar());
            PersonalShift shift = schedules.syncPersonalShift(target.id(), schedule.userId(), schedule.personalShift());
            syncReminders(target.id(), schedule.reminderMinutesBeforeList());
            return target.toDomain(
                    schedule.reminderMinutesBeforeList(),
                    new ScheduleShiftSides.Side(shift, side.rosterId()),
                    base.withAnniversary(anniversary.sinceYear(), anniversary.milestoneDays())
                            .withLunar(schedule.lunar()));
        }));
    }

    /**
     * 갓 넣은 일정의 곁 사실 — 넣은 값 그대로다(출처 줄·짝·가져온 원본 이음을 방금 이 값으로 적었다). 하위 조회로 다시 읽지 않는다.
     */
    private static ScheduleBaseSides.Base baseOfNew(Schedule schedule) {
        ScheduleBaseSides.OriginKind kind = ScheduleBaseSides.OriginKind.of(schedule);
        boolean calendar = schedule.source() == ScheduleSource.CALENDAR;
        return new ScheduleBaseSides.Base(
                kind,
                kind == ScheduleBaseSides.OriginKind.AI ? schedule.interpretationId() : null,
                kind == ScheduleBaseSides.OriginKind.AI ? schedule.origin() : ScheduleOrigin.none(),
                schedule.anniversarySinceYear(),
                schedule.milestoneDays(),
                schedule.externalCalendar(),
                calendar && schedule.origin().isPresent() ? schedule.origin() : ScheduleOrigin.none(),
                schedule.lunar());
    }

    /**
     * 새 행에는 지울 옛 이음이 없다. 짝이 있을 때만 쓴다(동기화의 묶음 만들기가 200개씩 부른다). 서버가 가져온 일정이면 그 원본
     * 이벤트와의 이음도 같은 트랜잭션에서 적는다({@link ScheduleImportLinks}).
     */
    private void pairNewRow(ScheduleEntity target, Schedule schedule) {
        if (schedule.externalCalendar().isPresent()) {
            schedules.syncDevicePair(target.id(), schedule.userId(), schedule.externalCalendar());
        }
        if (schedule.source() == ScheduleSource.CALENDAR && schedule.origin().isPresent()) {
            schedules.linkImported(target.id(), schedule.userId(), schedule.origin());
        }
    }

    /**
     * 일정 행과 알림 행을 각각 JDBC 묶음 하나로 넣는다({@link ScheduleBatchInserts}). 부르는 쪽의 트랜잭션이 있으면 그 안이다 —
     * 수정 기록의 "만들었다"가 같은 트랜잭션에 들어간다.
     */
    @Override
    public List<Schedule> insertAll(List<Schedule> batch) {
        if (batch.isEmpty()) {
            return List.of();
        }
        return ShiftDayConflict.translated(() -> transactionTemplate.execute(status -> {
            List<ScheduleEntity> entities =
                    batch.stream().map(ScheduleEntity::from).toList();
            schedules.persistAll(entities);
            for (int i = 0; i < batch.size(); i++) {
                pairNewRow(entities.get(i), batch.get(i));
            }
            schedules.insertOrigins(batch);
            Set<UUID> withoutAnniversary = schedules.insertAnniversaries(batch);
            schedules.insertLunars(batch);
            schedules.insertPersonalShifts(batch.stream()
                    .filter(schedule -> schedule.personalShift() != null)
                    .map(schedule ->
                            new ScheduleShiftSides.NewShift(schedule.id(), schedule.userId(), schedule.personalShift()))
                    .toList());
            schedules.insertReminders(batch.stream()
                    .flatMap(schedule -> Set.copyOf(schedule.reminderMinutesBeforeList()).stream()
                            .map(minutesBefore -> new ScheduleBatchInserts.ReminderRow(
                                    UuidV7.generate(), schedule.id(), minutesBefore)))
                    .toList());
            List<Schedule> saved = new ArrayList<>(batch.size());
            for (int i = 0; i < batch.size(); i++) {
                Schedule schedule = batch.get(i);
                ScheduleBaseSides.Base base = baseOfNew(schedule);
                saved.add(entities.get(i)
                        .toDomain(
                                schedule.reminderMinutesBeforeList(),
                                new ScheduleShiftSides.Side(schedule.personalShift(), null),
                                withoutAnniversary.contains(schedule.id())
                                        ? base.withAnniversary(null, List.of())
                                        : base));
            }
            return saved;
        }));
    }

    /**
     * 읽기·적용·저장을 한 트랜잭션에서 한다. 여기서 읽은 엔티티는 <b>관리 중</b>이므로, 도메인이
     * 계산한 값을 그 인스턴스에 얹으면 Hibernate가 만드는 UPDATE에 {@code WHERE version = ?}가 함께
     * 붙는다. 그 사이 남이 같은 행을 고쳤으면 0행이 되고 낙관적 잠금 실패가 올라온다 — 조용히
     * 덮어쓰는 대신 진 쪽이 그 사실을 안다.
     *
     * <p>{@code @Transactional}이 아니라 {@link TransactionTemplate}인 것은 이 클래스의 나머지와 같은
     * 이유다. 이 어댑터는 스프링 프록시 뒤가 아니라 도메인 포트로 노출된다.
     *
     * <p>개인 근무의 시각을 옮겨 그날 같은 시간대 근무와 겹치면 DB가 거절하고 {@code ShiftAlreadyExistsException}으로 올라간다
     * ({@link ShiftDayConflict}). 쓰기 셋(한 건 저장·묶음 넣기·고치기)이 모두 같다.
     */
    @Override
    public Optional<Schedule> update(UUID id, UUID userId, UnaryOperator<Schedule> mutation) {
        return Optional.ofNullable(ShiftDayConflict.translated(() -> transactionTemplate.execute(status -> {
            ScheduleEntity entity = schedules.findByIdAndUserId(id, userId).orElse(null);
            if (entity == null) {
                return null;
            }
            Schedule current = toDomainWithReminders(entity);
            Schedule mutated = mutation.apply(current);
            entity.apply(mutated);
            // 버전 충돌을 알림 반영보다 **먼저** 드러낸다. 뒤로 미루면 진 요청이 알림을 건드린 뒤에야
            // 되돌려지고, 롤백이 되기는 하지만 유니크 충돌이 먼저 터져 원인이 뒤바뀐다.
            schedules.flush();
            schedules.syncDevicePair(entity.id(), mutated.userId(), mutated.externalCalendar());
            // 기념일 줄을 맞춘다 — 성격이 기념일이 아닌 것으로 정해진 일정이면 두지 않는다(설계 7절 ScheduleShape).
            ScheduleBaseSides.Anniversary anniversary =
                    schedules.syncAnniversary(id, mutated.anniversarySinceYear(), mutated.milestoneDays());
            schedules.syncLunar(id, mutated.lunar());
            // 개인 근무 줄을 맞춘다 — 근무 종류 밖으로 옮겼으면 지운다(설계 7절), 시간대·날이 바뀌면 잠그고 같은 날을 본다.
            Schedule updated = mutated.withAnniversaryAsStored(anniversary.sinceYear(), anniversary.milestoneDays())
                    .withPersonalShiftAsStored(schedules.syncPersonalShift(id, userId, mutated.personalShift()));
            // 회차를 정하는 칸이 바뀌었으면 회차 예외를 새 규칙에 맞춘다 — 같은 트랜잭션이다. 버전이 방금 올랐으므로
            // 그 사이 회차 하나를 고친 요청과는 한쪽이 진다.
            seriesOverrides.follow(userId, current, updated);
            syncReminders(id, updated.reminderMinutesBeforeList());
            return updated;
        })));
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
                .findScheduleIdByDevicePair(userId, link.provider(), link.eventId())
                .flatMap(schedules::findById)
                .map(this::toDomainWithReminders);
    }

    @Override
    public List<Schedule> findAllByExternalCalendar(UUID userId, Collection<ExternalCalendarLink> links) {
        List<ExternalCalendarLink> present =
                links.stream().filter(ExternalCalendarLink::isPresent).toList();
        if (present.isEmpty()) {
            return List.of();
        }
        List<ScheduleEntity> found = schedules.findAllById(schedules.findScheduleIdsByDeviceEvents(
                userId, present.stream().map(ExternalCalendarLink::eventId).collect(Collectors.toSet())));
        return withReminders(found).stream()
                .filter(schedule -> present.stream().anyMatch(link -> link.sameEventAs(schedule.externalCalendar())))
                .toList();
    }

    @Override
    public Optional<Schedule> findImported(UUID userId, String platform, String externalId) {
        return schedules
                .findImportedScheduleId(userId, platform, externalId)
                .flatMap(schedules::findById)
                .map(this::toDomainWithReminders);
    }

    @Override
    public int deleteAllImported(UUID userId, String platform) {
        return transactionTemplate.execute(status -> schedules.softDelete(
                userId,
                schedules.findImportedScheduleIds(userId, platform),
                ScheduleDeletion.by(userId, ScheduleDeletedVia.SYNC)));
    }

    @Override
    public List<Schedule> reviveSyncDeleted(UUID userId, Collection<ExternalCalendarLink> links) {
        Map<String, List<String>> byProvider = links.stream()
                .filter(ExternalCalendarLink::isPresent)
                .collect(Collectors.groupingBy(
                        ExternalCalendarLink::provider,
                        Collectors.mapping(ExternalCalendarLink::eventId, Collectors.toList())));
        if (byProvider.isEmpty()) {
            return List.of();
        }
        List<UUID> revived = transactionTemplate.execute(status -> byProvider.entrySet().stream()
                .flatMap(entry -> schedules.reviveDevicePaired(userId, entry.getKey(), entry.getValue()).stream())
                .toList());
        return revived.isEmpty() ? List.of() : findAllByIdInAndUserId(revived, userId);
    }

    @Override
    public List<Schedule> findAllByIdInAndUserId(Collection<UUID> ids, UUID userId) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return withReminders(schedules.findByIdInAndUserId(ids, userId));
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
        return withReminders(schedules.findOverlapping(userId, from, to));
    }

    @Override
    public List<Schedule> findCountingDaysStartedBefore(UUID userId, OffsetDateTime to) {
        return withReminders(schedules.findCountingDaysStartedBefore(userId, to));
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
     *
     * <p><b>모든 조건은 상한보다 먼저 걸린다.</b> 카테고리는 SQL이 걸고, 장소는 잠긴 칸이라 SQL이 걸 수 없어
     * 여기서 걸되 <b>맞는 것이 상한만큼 모일 때까지 페이지를 넘겨 읽는다</b>({@link #nearestMatching}). 예전에는
     * 상한만큼 읽은 뒤에 걸러서, 가까운 일정이 많은 주에는 장소로 가리킨 일정이 하나도 남지 않았다.
     */
    @Override
    public List<ScheduleTargetView> findTargetCandidates(UUID userId, ScheduleTargetQuery query) {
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
        boolean onlyUnset = query.onlyCategoryIds().isEmpty();
        boolean exceptUnset = query.exceptCategoryIds().isEmpty();
        Collection<UUID> only = onlyUnset ? NO_CATEGORIES : query.onlyCategoryIds();
        Collection<UUID> except = exceptUnset ? NO_CATEGORIES : query.exceptCategoryIds();

        List<ScheduleEntity> rows = new ArrayList<>(nearestMatching(
                page -> schedules.findTargetsAtOrAfter(
                        userId,
                        fromUnset,
                        from,
                        toUnset,
                        to,
                        allDayUnset,
                        allDay,
                        onlyUnset,
                        only,
                        exceptUnset,
                        except,
                        query.anchor(),
                        page),
                location,
                query.limit()));
        rows.addAll(nearestMatching(
                page -> schedules.findTargetsBefore(
                        userId,
                        fromUnset,
                        from,
                        toUnset,
                        to,
                        allDayUnset,
                        allDay,
                        onlyUnset,
                        only,
                        exceptUnset,
                        except,
                        query.anchor(),
                        page),
                location,
                query.limit()));

        // **기간을 말했으면 반복 계열은 그 안에 회차가 있을 때만 남긴다.** SQL은 끝나지 않은 계열을 기간과 무관하게
        // 살리므로, 월요일에만 도는 "주간 회의"가 "수요일 회의 취소"에 걸린다. 규칙이 자바에 있어 여기서 걸되
        // 상한보다 먼저 건다.
        boolean ranged = !fromUnset && !toUnset;
        // 지운 회차만 있는 날은 걸리지 않고("수요일 회의 취소"가 이미 지운 수요일 회차에 걸리지 않게), 옮긴 회차는 새 시각으로
        // 걸린다. 예외는 남은 반복 계열들의 것을 조회 하나로 읽는다.
        Map<UUID, OccurrenceOverrides> overrides = ranged
                ? seriesOverrides.of(rows.stream()
                        .filter(ScheduleEntity::recurring)
                        .map(ScheduleEntity::id)
                        .distinct()
                        .toList())
                : Map.of();
        // 출처 방(메신저)과 기념일(회차 판정)은 곁 줄이다 — 후보 전부를 한 번에 읽는다.
        Map<UUID, ScheduleBaseSides.Base> bases = schedules.basesOf(
                rows.stream().map(ScheduleEntity::id).distinct().toList());
        return rows.stream()
                .filter(entity -> !ranged
                        || !entity.recurring()
                        || entity.occursWithin(
                                query.from(),
                                query.to(),
                                query.zone(),
                                overrides.getOrDefault(entity.id(), OccurrenceOverrides.none()),
                                bases.getOrDefault(entity.id(), ScheduleBaseSides.Base.NONE)))
                .sorted(java.util.Comparator.comparingLong(entity -> distanceFrom(query.anchor(), entity)))
                .limit(query.limit())
                .map(entity -> new ScheduleTargetView(
                        entity.id(),
                        entity.readTitle(),
                        entity.readDescription(),
                        entity.startAt(),
                        entity.endAt(),
                        entity.allDay(),
                        entity.categoryId(),
                        bases.getOrDefault(entity.id(), ScheduleBaseSides.Base.NONE)
                                .messenger()
                                .platform(),
                        bases.getOrDefault(entity.id(), ScheduleBaseSides.Base.NONE)
                                .messenger()
                                .roomId(),
                        entity.recurring()))
                .toList();
    }

    /** 끈 카테고리 조건의 자리를 채우는 값. 어떤 카테고리의 id도 아니다. */
    private static final Set<UUID> NO_CATEGORIES = Set.of(new UUID(0, 0));

    /** 장소로 거를 때 한 번에 읽는 수. 장소가 맞는 일정이 드문 달력에서도 몇 번이면 끝나게 크게 잡는다. */
    private static final int LOCATION_SCAN_PAGE_SIZE = 50;

    /**
     * 장소로 거를 때 한 방향에서 읽는 페이지 수의 상한. 잠긴 칸을 푸는 일은 행마다 복호화라, 맞는 것이 끝내
     * 안 나오는 조회가 사용자의 달력 전체를 풀지 않게 끊는다 — 한 방향에 500건이면 앵커 앞뒤로 몇 달치다.
     */
    private static final int LOCATION_SCAN_PAGES = 10;

    /**
     * 한 방향에서 앵커에 가까운 순으로 장소가 맞는 것을 {@code limit}만큼. 장소 조건이 없으면 한 번 읽고 끝난다.
     *
     * <p>페이지를 넘겨도 순서는 SQL의 정렬({@code startAt}, {@code id})이 정하므로 앞 페이지의 것이 언제나 더
     * 가깝다. 모인 만큼에서 멈춘다.
     */
    private static List<ScheduleEntity> nearestMatching(
            java.util.function.Function<Pageable, List<ScheduleEntity>> direction, String loweredLocation, int limit) {
        if (loweredLocation.isEmpty()) {
            return direction.apply(Pageable.ofSize(limit));
        }
        List<ScheduleEntity> matched = new ArrayList<>();
        for (int page = 0; page < LOCATION_SCAN_PAGES && matched.size() < limit; page++) {
            List<ScheduleEntity> rows = direction.apply(PageRequest.of(page, LOCATION_SCAN_PAGE_SIZE));
            rows.stream()
                    .filter(entity -> matchesLocation(entity, loweredLocation))
                    .forEach(matched::add);
            if (rows.size() < LOCATION_SCAN_PAGE_SIZE) {
                break;
            }
        }
        return matched.stream().limit(limit).toList();
    }

    private static boolean matchesLocation(ScheduleEntity entity, String loweredLocation) {
        if (loweredLocation.isEmpty()) {
            return true;
        }
        String actual = entity.readLocation();
        return actual != null && actual.toLowerCase(Locale.ROOT).contains(loweredLocation);
    }

    private static long distanceFrom(OffsetDateTime anchor, ScheduleEntity entity) {
        if (entity.recurring() || entity.startAt() == null) {
            return 0;
        }
        return Math.abs(java.time.temporal.ChronoUnit.MINUTES.between(anchor, entity.startAt()));
    }

    /**
     * <b>전체 개수는 글자 검색이 아닐 때만 준다.</b> 글자 조건이 SQL에 없으므로 DB가 셀 수 있는 것은
     * "종류·기간에 맞는 수"이고, 그것을 "찾은 수"라고 말하면 틀린 말이 된다. 화면은 값이 없으면
     * 그 줄을 그리지 않는다 — <b>없는 숫자를 지어내지 않는다.</b>
     */
    @Override
    public CursorPage<Schedule> search(UUID userId, ScheduleSearchCriteria criteria, OffsetDateTime anchor, int limit) {
        Optional<Long> totalElements = needle(criteria).isEmpty()
                ? Optional.of(schedules.countSearch(userId, criteria.categoryId(), criteria.period(), anchor))
                : Optional.empty();
        return searchPage(ownedChunks(userId, criteria), Map.of(), criteria, anchor, null, limit, totalElements);
    }

    @Override
    public CursorPage<Schedule> searchAfterCursor(
            UUID userId, ScheduleSearchCriteria criteria, ScheduleCursor cursor, int limit) {
        return searchPage(
                ownedChunks(userId, criteria), Map.of(), criteria, cursor.anchor(), cursor, limit, Optional.empty());
    }

    /** 검색 한 덩어리. 소유한 일정과 함께하는 일정이 같은 풀기·거르기를 쓰고 읽는 쿼리만 다르다. */
    @FunctionalInterface
    private interface ChunkReader {
        List<ScheduleEntity> read(OffsetDateTime anchor, OffsetDateTime cursorStartAt, UUID cursorId, int limit);
    }

    private ChunkReader ownedChunks(UUID userId, ScheduleSearchCriteria criteria) {
        return (anchor, cursorStartAt, cursorId, limit) -> schedules.searchChunk(
                userId, criteria.categoryId(), criteria.period(), anchor, cursorStartAt, cursorId, limit);
    }

    private ChunkReader joinedChunks(Collection<UUID> ids, ScheduleSearchCriteria criteria) {
        return (anchor, cursorStartAt, cursorId, limit) ->
                schedules.searchJoinedChunk(ids, criteria.period(), anchor, cursorStartAt, cursorId, limit);
    }

    /**
     * {@code UPCOMING}은 가까운 일정부터, 나머지는 최근 일정부터 읽는다. 쿼리는 기간과 커서마다 따로다 — 이유는
     * {@link ScheduleSearchQueriesImpl}에 적혀 있다.
     *
     * <p>검색어는 여기서 소문자로 낮춘다. {@code LOWER()}가 걸린 컬럼과 같은 기준으로 비교해야 대소문자
     * 구분 없는 일치가 된다. {@code Locale.ROOT}로 낮추는 것은 터키어 로케일에서 {@code I}가 점 없는
     * {@code ı}로 내려가 Postgres의 {@code LOWER()}와 어긋나는 것을 막기 위해서다. 검색어 없음은
     * {@code null}이 아니라 빈 문자열로 넘긴다.
     */
    private CursorPage<Schedule> searchPage(
            ChunkReader chunks,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            ScheduleCursor cursor,
            int limit,
            Optional<Long> totalElements) {
        String needle = needle(criteria);

        List<ScheduleEntity> matched = new ArrayList<>(limit + 1);
        OffsetDateTime scanStartAt = cursor == null ? null : cursor.startAt();
        UUID scanId = cursor == null ? null : cursor.id();

        // **채워질 때까지만 읽는다.** 커서가 (startAt, id) 위에 있지 글자 조건 위에 있지 않으므로,
        // 덩어리를 이어 읽으며 거르면 된다 — 전부 읽을 까닭이 없다. 걸리는 말이면 한두 덩어리에서
        // 끝나고, 하나도 안 걸리는 말일 때만 그 사람의 일정을 다 훑는다.
        for (int round = 0; round < MAX_CHUNKS && matched.size() <= limit; round++) {
            List<ScheduleEntity> fetched = chunks.read(anchor, scanStartAt, scanId, DECRYPT_CHUNK);
            for (ScheduleEntity entity : fetched) {
                if (entity.matches(needle, hidden.getOrDefault(entity.id(), HiddenFields.none()))) {
                    matched.add(entity);
                    if (matched.size() > limit) {
                        break;
                    }
                }
            }
            if (fetched.size() < DECRYPT_CHUNK) {
                break;
            }
            ScheduleEntity last = fetched.get(fetched.size() - 1);
            scanStartAt = last.startAt();
            scanId = last.id();
        }

        return toCursorPage(matched, limit, anchor, totalElements);
    }

    /**
     * 검색어는 여기서 한 번만 낮춘다. 견주는 쪽({@code ScheduleEntity.matches})도 낮춘 값을 쓰므로
     * 기준이 하나다. {@code Locale.ROOT}로 낮추는 것은 터키어 로케일에서 {@code I}가 점 없는
     * {@code ı}로 내려가 같은 글자가 안 맞게 되는 것을 막기 위해서다.
     */
    private static String needle(ScheduleSearchCriteria criteria) {
        return criteria.text() == null ? "" : criteria.text().toLowerCase(Locale.ROOT);
    }

    // 함께하는 일정. 조건은 위의 같은 이름 메서드와 같고 거르는 자리만 일정 id다. 포트({@code JoinedScheduleQueries})는
    // JpaJoinedScheduleQueries가 이것들로 낸다 — 이 클래스가 직접 구현하면 일정 저장소 빈이 그 포트의 후보로도 잡힌다.

    List<Schedule> findAllByIdIn(Collection<UUID> ids) {
        return ids.isEmpty() ? List.of() : withoutReminders(schedules.findVisibleByIdIn(ids));
    }

    List<Schedule> findOverlapping(Collection<UUID> ids, OffsetDateTime from, OffsetDateTime to) {
        return ids.isEmpty() ? List.of() : withoutReminders(schedules.findJoinedOverlapping(ids, from, to));
    }

    List<Schedule> findCountingDaysStartedBefore(Collection<UUID> ids, OffsetDateTime to) {
        return ids.isEmpty() ? List.of() : withoutReminders(schedules.findJoinedCountingDaysStartedBefore(ids, to));
    }

    List<Schedule> findOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf, int limit) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return withoutReminders(schedules.findJoinedOverdue(ids, since, asOf, PageRequest.of(0, limit)));
    }

    long countOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf) {
        return ids.isEmpty() ? 0 : schedules.countJoinedOverdue(ids, since, asOf);
    }

    CursorPage<Schedule> findFromAnchor(Collection<UUID> ids, OffsetDateTime anchor, int limit) {
        if (ids.isEmpty()) {
            return new CursorPage<>(List.of(), null, false);
        }
        List<ScheduleEntity> fetched = schedules.findJoinedFromAnchor(ids, anchor, Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit, anchor, Optional.empty());
    }

    CursorPage<Schedule> findAfterCursor(Collection<UUID> ids, ScheduleCursor cursor, int limit) {
        if (ids.isEmpty()) {
            return new CursorPage<>(List.of(), null, false);
        }
        List<ScheduleEntity> fetched = schedules.findJoinedAfterCursor(
                ids, cursor.anchor(), cursor.startAt(), cursor.id(), Pageable.ofSize(limit + 1));
        return toCursorPage(fetched, limit, cursor.anchor(), Optional.empty());
    }

    CursorPage<Schedule> search(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            int limit) {
        if (ids.isEmpty()) {
            return new CursorPage<>(
                    List.of(), null, false, needle(criteria).isEmpty() ? Optional.of(0L) : Optional.empty());
        }
        Optional<Long> totalElements = needle(criteria).isEmpty()
                ? Optional.of(schedules.countJoinedSearch(ids, criteria.period(), anchor))
                : Optional.empty();
        return searchPage(joinedChunks(ids, criteria), hidden, criteria, anchor, null, limit, totalElements);
    }

    CursorPage<Schedule> searchAfterCursor(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            ScheduleCursor cursor,
            int limit) {
        if (ids.isEmpty()) {
            return new CursorPage<>(List.of(), null, false);
        }
        return searchPage(
                joinedChunks(ids, criteria), hidden, criteria, cursor.anchor(), cursor, limit, Optional.empty());
    }

    /** 알림은 읽지 않는다 — 소유자의 것이고, 함께하는 사람에게는 멤버 행의 알림이 덮인다. */
    private List<Schedule> withoutReminders(List<ScheduleEntity> fetched) {
        Map<UUID, ScheduleShiftSides.Side> sides = sidesOf(fetched);
        Map<UUID, ScheduleBaseSides.Base> bases = basesOf(fetched);
        return fetched.stream()
                .map(entity -> entity.toDomain(
                        List.of(),
                        sides.getOrDefault(entity.id(), ScheduleShiftSides.Side.NONE),
                        bases.getOrDefault(entity.id(), ScheduleBaseSides.Base.NONE)))
                .toList();
    }

    /** 알림과 근무 쪽 사실을 묶어 읽는다(목록 하나에 한 번씩). */
    private List<Schedule> withReminders(List<ScheduleEntity> fetched) {
        Map<UUID, List<Integer>> remindersByScheduleId = remindersByScheduleId(fetched);
        Map<UUID, ScheduleShiftSides.Side> sides = sidesOf(fetched);
        Map<UUID, ScheduleBaseSides.Base> bases = basesOf(fetched);
        return fetched.stream()
                .map(entity -> entity.toDomain(
                        remindersByScheduleId.getOrDefault(entity.id(), List.of()),
                        sides.getOrDefault(entity.id(), ScheduleShiftSides.Side.NONE),
                        bases.getOrDefault(entity.id(), ScheduleBaseSides.Base.NONE)))
                .toList();
    }

    /** 출처·기념일·캘린더 이음 곁 줄을 묶어 읽는다(목록 하나에 한 번씩, 재설계 PR-E — 예전에는 일정 행마다 하위 조회 일곱). */
    private Map<UUID, ScheduleBaseSides.Base> basesOf(List<ScheduleEntity> entities) {
        return entities.isEmpty()
                ? Map.of()
                : schedules.basesOf(entities.stream().map(ScheduleEntity::id).toList());
    }

    private ScheduleBaseSides.Base baseOf(UUID scheduleId) {
        return schedules.basesOf(List.of(scheduleId)).getOrDefault(scheduleId, ScheduleBaseSides.Base.NONE);
    }

    private Map<UUID, ScheduleShiftSides.Side> sidesOf(List<ScheduleEntity> entities) {
        return entities.isEmpty()
                ? Map.of()
                : schedules.shiftSides(entities.stream().map(ScheduleEntity::id).toList());
    }

    private ScheduleShiftSides.Side sideOf(UUID scheduleId) {
        return schedules.shiftSides(List.of(scheduleId)).getOrDefault(scheduleId, ScheduleShiftSides.Side.NONE);
    }

    @Override
    public void deleteById(UUID id, ScheduleDeletion deletion) {
        // 행은 남고 지움 표시만 한다 — 알림·하위 작업·멤버는 그대로 남아 되살리면 돌아온다.
        // 이미 지운 행이면 0행이고, 그것을 실패로 만들지 않는 이유는 포트 쪽에 적어 뒀다.
        transactionTemplate.executeWithoutResult(status -> schedules.softDelete(null, List.of(id), deletion));
    }

    private CursorPage<Schedule> toCursorPage(
            List<ScheduleEntity> fetched, int limit, OffsetDateTime anchor, Optional<Long> totalElements) {
        boolean hasNext = fetched.size() > limit;
        List<ScheduleEntity> pageEntities = hasNext ? fetched.subList(0, limit) : fetched;

        List<Schedule> content = withReminders(pageEntities);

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
        return entity.toDomain(minutesBeforeList, sideOf(entity.id()), baseOf(entity.id()));
    }
}
