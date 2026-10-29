package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;

/**
 * 제안이 쓰는 조건을 일정 조회로 옮긴다 — 같은 방의 재공지 알아보기와, 서버가 정해 둔 대상을 고칠 수 있는지 보는 확인.
 * {@code domain:interpretation}과 {@code domain:schedule}을 함께 아는 곳이 {@code app:api}뿐이라 매핑을 여기에 둔다.
 *
 * <p><b>이 어댑터가 받는 것은 {@link ScheduleReference} 하나다.</b> 바뀐 뒤의 값은 그 타입에 담기지
 * 않으므로 조회 조건에 섞여 들어올 길이 없다 — 예전에 "옮겨 갈 곳"으로 대상을 뒤지던 버그가 여기서
 * 구조적으로 막힌다.
 *
 * <p><b>편집자로 함께하는 일정도 후보다</b>({@link SharedTargetSchedules}, 2026-09-28 결정). 내 일정은 쿼리로, 함께하는 일정은
 * 한 번에 읽어 같은 조건을 여기서 건다. 할 일인지는 소유자 종류로 보고, 가린 장소로는 거르지 않는다. 그런 후보에는
 * {@link ScheduleTargetCandidate#shared} 표시가 붙는다 — 취소가 뺀다.
 *
 * <p>정해 둔 대상({@link #findWritable})에는 <b>다른 사람에게 닿는지</b>도 싣는다 — 모임 일정·함께하는 일정은 자동으로 반영하지 않는다.
 */
final class ReferenceScheduleTargetFinder implements ScheduleTargetFinder {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryRepository categories;
    private final ScheduleCompletions completions;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    /** 반복 후보가 가리킨 회차를 셀 때 따르는 회차 예외. 비었으면(시험) 예외 없이 센다. */
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    /**
     * 정해 둔 대상({@link #findWritable})을 이 사람이 고칠 수 있는지 — 함께 편집하는 사람이면 소유자의 일정을 읽는다. 비었으면
     */
    private final ResolveScheduleAccess access;

    private final SharedTargetSchedules shared;

    /** 일정마다 그 일정의 성격 — 종류가 없는 모임 일정은 성격이 일정에 적혀 있다({@code ScheduleMembers#ownerCategoryTypesOf}). */
    private final Function<Collection<UUID>, Map<UUID, String>> scheduleTypes;

    /** 이 사람이 주인인 할 일 성격의 모임 일정(숨긴 것 제외). 모임 일정은 종류가 없어 종류 id로는 할 일인지 알 수 없다. */
    private final Function<UUID, Set<UUID>> ownedTeamTodos;

    /** 이 일정에 소유자 말고 함께하는 사람이 있는가 — 있으면 고치거나 지우는 일이 그 사람들에게도 닿는다. */
    private final Predicate<UUID> sharedWithOthers;

    /** 회차 예외·권한·함께하는 일정을 모르는 조회(시험). */
    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock) {
        this(schedules, categories, completions, timezones, clock, null, null, SharedTargetSchedules.NONE);
    }

    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess access,
            SharedTargetSchedules shared) {
        this(
                schedules,
                categories,
                completions,
                timezones,
                clock,
                occurrenceOverrides,
                access,
                shared,
                ids -> Map.of(),
                userId -> Set.of());
    }

    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess access,
            SharedTargetSchedules shared,
            Function<Collection<UUID>, Map<UUID, String>> scheduleTypes,
            Function<UUID, Set<UUID>> ownedTeamTodos) {
        this(
                schedules,
                categories,
                completions,
                timezones,
                clock,
                occurrenceOverrides,
                access,
                shared,
                scheduleTypes,
                ownedTeamTodos,
                scheduleId -> false);
    }

    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess access,
            SharedTargetSchedules shared,
            Function<Collection<UUID>, Map<UUID, String>> scheduleTypes,
            Function<UUID, Set<UUID>> ownedTeamTodos,
            Predicate<UUID> sharedWithOthers) {
        this.sharedWithOthers = sharedWithOthers;
        this.scheduleTypes = scheduleTypes;
        this.ownedTeamTodos = ownedTeamTodos;
        this.schedules = schedules;
        this.categories = categories;
        this.completions = completions;
        this.timezones = timezones;
        this.clock = clock;
        this.occurrenceOverrides = occurrenceOverrides;
        this.access = access;
        this.shared = shared;
    }

    @Override
    public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
        List<ScheduleTargetCandidate> found = new ArrayList<>(find(userId, reference, limit));
        found.addAll(sharedMatching(userId, reference, limit));
        return found;
    }

    /**
     * 고른 순서를 지킨다. 가까운 순 조회와 같은 조건(살아 있고 가져온 것이 아닌, 장소)을 여기서 다시 건다 — 장소는
     * 잠긴 칸이라 조회가 걸지 못한다.
     */
    @Override
    public List<ScheduleTargetCandidate> findCandidatesByIds(
            UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, ScheduleTargetCandidate> byId = new java.util.HashMap<>();
        ownedByIds(userId, reference, scheduleIds).forEach(candidate -> byId.put(candidate.scheduleId(), candidate));
        Set<UUID> asked = Set.copyOf(scheduleIds);
        List<SharedTargetSchedules.SharedTarget> sharedAsked = shared.editableBy(userId).stream()
                .filter(target -> asked.contains(target.seen().id()))
                .filter(target -> !byId.containsKey(target.seen().id()))
                .filter(target -> locatedAt(target.seen(), loweredLocation(reference)))
                .toList();
        sharedCandidates(userId, reference, sharedAsked)
                .forEach(candidate -> byId.put(candidate.scheduleId(), candidate));
        return scheduleIds.stream()
                .map(byId::get)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    private List<ScheduleTargetCandidate> ownedByIds(UUID userId, ScheduleReference reference, List<UUID> scheduleIds) {
        String location = loweredLocation(reference);
        Map<UUID, Schedule> byId = schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                .filter(schedule -> !schedule.isReadOnly())
                .filter(schedule -> location == null
                        || (schedule.location() != null
                                && schedule.location().toLowerCase(Locale.ROOT).contains(location)))
                .collect(Collectors.toMap(Schedule::id, Function.identity()));
        List<ScheduleTargetView> views = scheduleIds.stream()
                .map(byId::get)
                .filter(schedule -> schedule != null)
                .map(ReferenceScheduleTargetFinder::viewOf)
                .toList();
        Set<UUID> completed = completedTodos(userId, views);
        Map<UUID, ScheduleTargetCandidate.PointedOccurrence> pointed = pointedOccurrences(
                userId,
                byId.values().stream()
                        .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                        .toList(),
                reference);
        return views.stream()
                .map(view -> toCandidate(view, completed.contains(view.id()), pointed.get(view.id())))
                .toList();
    }

    /**
     * 서버가 정해 둔 대상. 소유자이거나 <b>함께 편집하는 사람</b>이면 소유자의 일정을 후보 모양으로 읽는다 — 보기·체크만 가능한
     * 자리, 없는 일정, 가져온 일정, 지운 일정은 빈 값이다. 가르지 않는다: 남의 일정이 있는지를 알려 주게 된다.
     */
    @Override
    public Optional<WritableTarget> findWritable(UUID userId, ScheduleReference reference) {
        return findFor(userId, reference, false);
    }

    /**
     * 그 사람의 알림만 바꾸는 변경의 대상. 고칠 수 있는 대상에 더해 참여자 편집이 꺼진 모임 일정의 참여자도 그 일정이다 — 알림은 그 사람의
     * 멤버 줄에 적는다({@link ScheduleAccess#canChangeOwnTeamReminders}, 2026-10-29 결정).
     */
    @Override
    public Optional<WritableTarget> findForOwnReminders(UUID userId, ScheduleReference reference) {
        return findFor(userId, reference, true);
    }

    private Optional<WritableTarget> findFor(UUID userId, ScheduleReference reference, boolean ownReminders) {
        UUID scheduleId = reference.scheduleId();
        Optional<ScheduleAccess> granted = accessOf(userId, scheduleId);
        if (granted.isEmpty()
                || !(granted.get().canEdit() || (ownReminders && granted.get().canChangeOwnTeamReminders()))) {
            return Optional.empty();
        }
        UUID ownerId = granted.get().ownerId();
        Optional<ScheduleTargetCandidate> found =
                findCandidatesByIds(ownerId, ScheduleReference.fixed(scheduleId), List.of(scheduleId)).stream()
                        .findFirst();
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> todoCategories = todoCategoriesOf(ownerId);
        boolean todo = schedules
                        .findByIdAndUserId(scheduleId, ownerId)
                        .map(Schedule::categoryId)
                        .filter(todoCategories::contains)
                        .isPresent()
                || ownedTeamTodos.apply(ownerId).contains(scheduleId);
        return Optional.of(new WritableTarget(
                granted.get().isOwner() ? found.get() : found.get().asShared(), todo, reachesOthers(granted.get())));
    }

    /**
     * 이 대상을 고치거나 지우면 다른 사람에게도 닿는가 — 모임 일정(멤버 모두의 달력), 함께 편집하는 남의 일정(소유자와 다른 멤버), 함께하는
     * 사람이 있는 내 일정이다.
     */
    private boolean reachesOthers(ScheduleAccess granted) {
        return granted.teamPlace().isPresent() || !granted.isOwner() || sharedWithOthers.test(granted.scheduleId());
    }

    private Optional<ScheduleAccess> accessOf(UUID userId, UUID scheduleId) {
        try {
            return Optional.of(access.of(userId, scheduleId));
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
    }

    private static ScheduleTargetView viewOf(Schedule schedule) {
        return new ScheduleTargetView(
                schedule.id(),
                schedule.title(),
                schedule.description(),
                schedule.startAt(),
                schedule.endAt(),
                schedule.allDay(),
                schedule.categoryId(),
                schedule.origin().platform(),
                schedule.origin().roomId(),
                schedule.recurrence() != ScheduleRecurrence.NONE);
    }

    private List<ScheduleTargetCandidate> find(UUID userId, ScheduleReference reference, int limit) {
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        ScheduleTargetQuery query = new ScheduleTargetQuery(
                reference.from(),
                reference.to(),
                reference.location(),
                reference.allDay(),
                anchor,
                limit,
                Set.of(),
                Set.of(),
                timezones.timezoneOf(userId));
        List<ScheduleTargetView> views = schedules.findTargetCandidates(userId, query);
        Set<UUID> completed = completedTodos(userId, views);
        List<UUID> recurringIds = views.stream()
                .filter(ScheduleTargetView::recurring)
                .map(ScheduleTargetView::id)
                .toList();
        Map<UUID, ScheduleTargetCandidate.PointedOccurrence> pointed = recurringIds.isEmpty()
                ? Map.of()
                : pointedOccurrences(userId, schedules.findAllByIdInAndUserId(recurringIds, userId), reference);
        return views.stream()
                .map(view -> toCandidate(view, completed.contains(view.id()), pointed.get(view.id())))
                .toList();
    }

    /**
     * 함께하는 일정 중 조건에 맞는 것, 앵커에 가까운 순으로 {@code limit}건. 조건은 내 일정 쿼리
     * ({@code MATCHES_TARGET_REFERENCE})와 같다 — 기간은 겹침으로 보고 살아 있는 반복 계열은 살린다. 회차 예외로 기간 안에
     * 옮겨 온 회차까지는 보지 않는다. 장소는 이 사람이 보는 장소로 건다(가렸으면 장소로 찾히지 않는다).
     */
    private List<ScheduleTargetCandidate> sharedMatching(UUID userId, ScheduleReference reference, int limit) {
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        String location = loweredLocation(reference);
        List<SharedTargetSchedules.SharedTarget> matching = shared.editableBy(userId).stream()
                .filter(target -> reference.allDay() == null || target.seen().allDay() == reference.allDay())
                .filter(target -> locatedAt(target.seen(), location))
                .filter(target -> within(target.seen(), reference.from(), reference.to()))
                .sorted(java.util.Comparator.comparingLong(target -> distance(target.seen(), anchor)))
                .limit(limit)
                .toList();
        return sharedCandidates(userId, reference, matching);
    }

    private List<ScheduleTargetCandidate> sharedCandidates(
            UUID userId, ScheduleReference reference, List<SharedTargetSchedules.SharedTarget> targets) {
        if (targets.isEmpty()) {
            return List.of();
        }
        List<UUID> todos = targets.stream()
                .filter(SharedTargetSchedules.SharedTarget::todo)
                .map(SharedTargetSchedules.SharedTarget::seen)
                .filter(schedule -> schedule.recurrence() == ScheduleRecurrence.NONE)
                .map(Schedule::id)
                .toList();
        Set<UUID> completed = todos.isEmpty() ? Set.of() : completions.completedAmong(todos);
        List<Schedule> seen =
                targets.stream().map(SharedTargetSchedules.SharedTarget::seen).toList();
        Map<UUID, ScheduleTargetCandidate.PointedOccurrence> pointed = pointedOccurrences(
                userId,
                seen.stream()
                        .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                        .toList(),
                reference);
        return seen.stream()
                .map(schedule -> toCandidate(
                                viewOf(schedule), completed.contains(schedule.id()), pointed.get(schedule.id()))
                        .asShared())
                .toList();
    }

    private static String loweredLocation(ScheduleReference reference) {
        return reference.location() == null || reference.location().isBlank()
                ? null
                : reference.location().strip().toLowerCase(Locale.ROOT);
    }

    private static boolean locatedAt(Schedule schedule, String loweredLocation) {
        return loweredLocation == null
                || (schedule.location() != null
                        && schedule.location().toLowerCase(Locale.ROOT).contains(loweredLocation));
    }

    private static boolean within(Schedule schedule, OffsetDateTime from, OffsetDateTime to) {
        if (schedule.startAt() == null) {
            return false;
        }
        boolean recurring = schedule.recurrence() != ScheduleRecurrence.NONE;
        OffsetDateTime end = schedule.endAt() != null ? schedule.endAt() : schedule.startAt();
        boolean afterFrom = from == null
                || !schedule.startAt().isBefore(from)
                || end.isAfter(from)
                || (recurring
                        && (schedule.recurrenceEndAt() == null
                                || !schedule.recurrenceEndAt().isBefore(from)));
        boolean beforeTo = to == null || schedule.startAt().isBefore(to);
        return afterFrom && beforeTo;
    }

    /** 반복 계열은 0 — 그 시작은 첫 회차라 거리로 재면 살아 있는 계열이 밀려난다. */
    private static long distance(Schedule schedule, OffsetDateTime anchor) {
        if (schedule.recurrence() != ScheduleRecurrence.NONE) {
            return 0;
        }
        return Math.abs(java.time.Duration.between(anchor, schedule.startAt()).getSeconds());
    }

    /**
     * 반복 후보마다 <b>이 요청이 가리킨 회차</b> — 말한 기간 안의 첫 회차, 없으면(끝만 말했으면) 그 뒤 첫 회차, 기간을 말하지
     * 않았으면 지금 이후 다음 회차다. 회차 예외를 따르고(지운 회차는 건너뛰고 옮긴 회차는 새 시각), 날은 사용자 시간대로
     * 센다. 제안이 이 날짜를 고정해 두고 "이번 회차만" 반영이 쓴다 — 읽을 때마다 다시 계산하면 수락하는 날에 따라 가리키는
     * 회차가 바뀐다. 가리킬 회차가 없으면(계열이 끝남) 키가 없다.
     */
    private Map<UUID, ScheduleTargetCandidate.PointedOccurrence> pointedOccurrences(
            UUID userId, List<Schedule> recurring, ScheduleReference reference) {
        if (recurring.isEmpty()) {
            return Map.of();
        }
        java.time.ZoneId zone = timezones.timezoneOf(userId);
        Map<UUID, OccurrenceOverrides> overrides = occurrenceOverrides == null
                ? Map.of()
                : occurrenceOverrides.of(recurring.stream().map(Schedule::id).toList());
        OffsetDateTime from = reference.from() != null ? reference.from() : OffsetDateTime.now(clock);
        Map<UUID, ScheduleTargetCandidate.PointedOccurrence> pointed = new java.util.HashMap<>();
        for (Schedule schedule : recurring) {
            ScheduleOccurrences.of(schedule, zone, overrides.getOrDefault(schedule.id(), OccurrenceOverrides.none()))
                    .pointedBy(from, reference.to())
                    .ifPresent(occurrence -> pointed.put(
                            schedule.id(),
                            new ScheduleTargetCandidate.PointedOccurrence(
                                    occurrence.originalDate(),
                                    occurrence.startAt(),
                                    occurrence.endAt(),
                                    occurrence.allDay())));
        }
        return pointed;
    }

    /**
     * 해낸 할 일. <b>회차가 하나뿐인 할 일(TODO 종류)</b>에 완료 기록이 있으면 해낸 것이다 — 반복하는 할 일은 다음
     * 회차가 남아 있어 해냈다고 할 수 없다. 할 일 종류가 없거나 후보에 할 일이 없으면 기록을 읽지 않는다.
     */
    private Set<UUID> completedTodos(UUID userId, List<ScheduleTargetView> views) {
        if (views.isEmpty()) {
            return Set.of();
        }
        Set<UUID> todoCategories = categoriesOf(userId, CategoryType.TODO);
        List<UUID> uncategorized = views.stream()
                .filter(view -> !view.recurring() && view.categoryId() == null)
                .map(ScheduleTargetView::id)
                .toList();
        // 종류가 없는 일정 중 모임 일정은 일정에 적힌 성격으로 본다.
        Map<UUID, String> teamTypes = uncategorized.isEmpty() ? Map.of() : scheduleTypes.apply(uncategorized);
        List<UUID> todos = views.stream()
                .filter(view -> !view.recurring())
                .filter(view -> view.categoryId() == null
                        ? CategoryType.TODO.name().equals(teamTypes.get(view.id()))
                        : todoCategories.contains(view.categoryId()))
                .map(ScheduleTargetView::id)
                .toList();
        return todos.isEmpty() ? Set.of() : completions.completedAmong(todos);
    }

    private Set<UUID> todoCategoriesOf(UUID userId) {
        return categoriesOf(userId, CategoryType.TODO);
    }

    private Set<UUID> categoriesOf(UUID userId, CategoryType type) {
        return categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == type)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
    }

    /** 손으로 만든 일정에는 출처가 없다. */
    private static ScheduleTargetCandidate toCandidate(
            ScheduleTargetView view, boolean completed, ScheduleTargetCandidate.PointedOccurrence occurrence) {
        return new ScheduleTargetCandidate(
                view.id(),
                view.title(),
                view.description(),
                view.startAt(),
                view.endAt(),
                view.allDay(),
                InterpretationOrigin.of(view.sourcePlatform(), view.sourceRoomId()),
                view.recurring(),
                completed,
                occurrence);
    }
}
