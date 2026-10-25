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
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleMeaningVector;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;

/**
 * 해석이 뽑아낸 조건을 일정 조회로 옮긴다. {@code domain:interpretation}과 {@code domain:schedule}을
 * 함께 아는 곳이 {@code app:api}뿐이라 매핑을 여기에 둔다.
 *
 * <p><b>이 어댑터가 받는 것은 {@link ScheduleReference} 하나다.</b> 바뀐 뒤의 값은 그 타입에 담기지
 * 않으므로 조회 조건에 섞여 들어올 길이 없다 — 예전에 "옮겨 갈 곳"으로 대상을 뒤지던 버그가 여기서
 * 구조적으로 막힌다.
 *
 * <p>조건이 하나도 없는 요청("발표 준비 자료 일주일 미뤄줘")도 그대로 넘긴다. 기본 기간을 만들어
 * 끼우지 않는 이유는 <b>범위를 만들어 내면 그 밖의 정답을 아예 못 찾기 때문이다</b> — 조건 없이
 * 앵커에 가까운 순으로 상한만큼 가져오면, 후보가 적을 때 먼 일정도 자연스럽게 들어온다.
 *
 * <p><b>편집자로 함께하는 일정도 후보다</b>({@link SharedTargetSchedules}, 2026-09-28 결정). 내 일정은 쿼리로, 함께하는 일정은
 * 한 번에 읽어 같은 조건을 여기서 건다. 할 일인지는 소유자 종류로 보고, 가린 장소로는 거르지 않으며, 메모를 가린 일정은 뜻으로
 * 찾지 않는다. 그런 후보에는 {@link ScheduleTargetCandidate#shared} 표시가 붙는다 — 취소가 뺀다.
 */
final class ReferenceScheduleTargetFinder implements ScheduleTargetFinder {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryRepository categories;
    private final ScheduleCompletions completions;
    private final UserTimezoneResolver timezones;
    private final Clock clock;
    private final ScheduleMatchVectors matchVectors;
    private final ScheduleMatchIndexer indexer;
    private final EmbeddingGateway embeddings;
    /** 찾다가 만난 빈 벡터를 그 자리에서 채우는 수의 상한. 넘는 것은 이번에는 빠지고 채우기 작업이 줍는다. */
    private final int lazyFillLimit;
    /** 반복 후보가 가리킨 회차를 셀 때 따르는 회차 예외. 비었으면(시험) 예외 없이 센다. */
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    /**
     * 정해 둔 대상({@link #findWritable})을 이 사람이 고칠 수 있는지 — 함께 편집하는 사람이면 소유자의 일정을 읽는다. 비었으면
     */
    private final ResolveScheduleAccess access;

    private final SharedTargetSchedules shared;

    /** 일정마다 그 일정의 성격 — 종류가 없는 모임 일정은 성격이 일정에 적혀 있다({@code ScheduleMembers#ownerCategoryTypesOf}). */
    private final Function<Collection<UUID>, Map<UUID, String>> scheduleTypes;

    /**
     * 이 사람이 주인인 할 일 성격의 모임 일정(숨긴 것 제외). 모임 일정은 종류가 없어 종류 id로 거르는 "할 일만" 조회에 걸리지 않는다
     * — 따로 더하고, "할 일 아닌 것"에서는 뺀다. 참여자로 함께하는 모임 할 일은 함께하는 쪽({@link SharedTargetSchedules})이 성격으로
     * 가른다.
     */
    private final Function<UUID, Set<UUID>> ownedTeamTodos;

    /** 의미 벡터 없이 가까운 것만 찾는 조회(시험). */
    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock) {
        this(
                schedules,
                categories,
                completions,
                timezones,
                clock,
                null,
                null,
                null,
                0,
                null,
                null,
                SharedTargetSchedules.NONE);
    }

    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock,
            ScheduleMatchVectors matchVectors,
            ScheduleMatchIndexer indexer,
            EmbeddingGateway embeddings,
            int lazyFillLimit,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess access,
            SharedTargetSchedules shared) {
        this(
                schedules,
                categories,
                completions,
                timezones,
                clock,
                matchVectors,
                indexer,
                embeddings,
                lazyFillLimit,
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
            ScheduleMatchVectors matchVectors,
            ScheduleMatchIndexer indexer,
            EmbeddingGateway embeddings,
            int lazyFillLimit,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ResolveScheduleAccess access,
            SharedTargetSchedules shared,
            Function<Collection<UUID>, Map<UUID, String>> scheduleTypes,
            Function<UUID, Set<UUID>> ownedTeamTodos) {
        this.scheduleTypes = scheduleTypes;
        this.ownedTeamTodos = ownedTeamTodos;
        this.schedules = schedules;
        this.categories = categories;
        this.completions = completions;
        this.timezones = timezones;
        this.clock = clock;
        this.matchVectors = matchVectors;
        this.indexer = indexer;
        this.embeddings = embeddings;
        this.lazyFillLimit = lazyFillLimit;
        this.occurrenceOverrides = occurrenceOverrides;
        this.access = access;
        this.shared = shared;
    }

    @Override
    public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
        List<ScheduleTargetCandidate> found = new ArrayList<>(find(userId, reference, limit, Set.of(), Set.of()));
        found.addAll(sharedMatching(userId, reference, limit, todo -> true));
        return found;
    }

    /**
     * 할 일 성격 카테고리의 일정만. <b>종류는 조회 조건으로 건다</b> — 상한만큼 꺼낸 뒤에 거르면 할 일 일정이
     * 상한 밖으로 밀려 있을 때 하나도 남지 않고, 일정마다 카테고리를 되짚는 조회가 후보 수만큼 더 난다.
     */
    @Override
    public List<ScheduleTargetCandidate> findTodoCandidates(UUID userId, ScheduleReference reference, int limit) {
        Set<UUID> todoCategories = todoCategoriesOf(userId);
        List<ScheduleTargetCandidate> found = new ArrayList<>(
                todoCategories.isEmpty() ? List.of() : find(userId, reference, limit, todoCategories, Set.of()));
        found.addAll(teamTodosMatching(userId, reference, limit));
        found.addAll(sharedMatching(userId, reference, limit, todo -> todo));
        return found;
    }

    /**
     * 내가 주인인 모임 할 일 중 조건에 맞는 것, 앵커에 가까운 순으로 {@code limit}건. 조건은 함께하는 일정의 것과 같다(기간 겹침·
     * 종일·장소). 모임 할 일은 대개 몇 개뿐이라 일정을 읽어 거른다.
     */
    private List<ScheduleTargetCandidate> teamTodosMatching(UUID userId, ScheduleReference reference, int limit) {
        Set<UUID> ids = ownedTeamTodos.apply(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        String location = loweredLocation(reference);
        List<UUID> matching = schedules.findAllByIdInAndUserId(ids, userId).stream()
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                .filter(schedule -> reference.allDay() == null || schedule.allDay() == reference.allDay())
                .filter(schedule -> locatedAt(schedule, location))
                .filter(schedule -> within(schedule, reference.from(), reference.to()))
                .sorted(java.util.Comparator.comparingLong(schedule -> distance(schedule, anchor)))
                .limit(limit)
                .map(Schedule::id)
                .toList();
        return matching.isEmpty() ? List.of() : ownedByIds(userId, reference, matching);
    }

    /**
     * 할 일이 <b>아닌</b> 일정. 카테고리가 없는 일정도 여기 든다. 할 일 카테고리가 하나도 없으면 전부가 할 일 아닌
     * 일정이다.
     */
    @Override
    public List<ScheduleTargetCandidate> findNonTodoCandidates(UUID userId, ScheduleReference reference, int limit) {
        Set<UUID> teamTodos = ownedTeamTodos.apply(userId);
        List<ScheduleTargetCandidate> found =
                new ArrayList<>(find(userId, reference, limit, Set.of(), todoCategoriesOf(userId)).stream()
                        .filter(candidate -> !teamTodos.contains(candidate.scheduleId()))
                        .toList());
        found.addAll(sharedMatching(userId, reference, limit, todo -> !todo));
        return found;
    }

    /**
     * 기간은 보지 않고(날짜를 말하지 않은 요청의 조회다) 종일·종류 조건은 건다. 빈 벡터는 앞에서부터
     * {@code lazyFillLimit}건까지 그 자리에서 뜬다 — 방금 만든 일정이 커밋 뒤 뜨기를 아직 못 마쳤을 수 있다.
     */
    @Override
    public List<ScheduleMeaningVector> findMeaningVectors(
            UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
        if (matchVectors == null) {
            return List.of();
        }
        List<ScheduleMeaningVector> vectors = new ArrayList<>(ownedMeaningVectors(userId, reference, todosOnly, limit));
        vectors.addAll(sharedMeaningVectors(userId, reference, todosOnly));
        return vectors;
    }

    private List<ScheduleMeaningVector> ownedMeaningVectors(
            UUID userId, ScheduleReference reference, boolean todosOnly, int limit) {
        Set<UUID> only = Set.of();
        if (todosOnly) {
            only = todoCategoriesOf(userId);
            List<ScheduleMeaningVector> teamTodos = teamTodoMeaningVectors(userId, reference);
            if (only.isEmpty()) {
                return teamTodos;
            }
            List<ScheduleMeaningVector> vectors =
                    new ArrayList<>(categorizedMeaningVectors(userId, reference, only, limit));
            vectors.addAll(teamTodos);
            return vectors;
        }
        return categorizedMeaningVectors(userId, reference, only, limit);
    }

    /**
     * 내가 주인인 모임 할 일의 벡터 — 종류가 없어 종류 id로 거르는 조회에 걸리지 않는다(가까운 순 찾기의 {@link #teamTodosMatching}과
     * 같은 까닭). 종일 조건과, 살아 있고 가져온 것이 아닌지를 여기서 건다. 숨긴 모임 일정은 고르는 조회가 이미 뺐다.
     */
    private List<ScheduleMeaningVector> teamTodoMeaningVectors(UUID userId, ScheduleReference reference) {
        Set<UUID> ids = ownedTeamTodos.apply(userId);
        if (ids.isEmpty()) {
            return List.of();
        }
        List<UUID> kept = schedules.findAllByIdInAndUserId(ids, userId).stream()
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
                // CALENDAR-TABLES-LEGACY: 읽기 전용을 source = 'IMPORTED'로 가른다 — A2에서 schedules.read_only로
                // 바꾼다(calendar-tables-redesign-2026-10-26)
                .filter(schedule -> schedule.source() != ScheduleSource.IMPORTED)
                .filter(schedule -> reference.allDay() == null || schedule.allDay() == reference.allDay())
                .map(Schedule::id)
                .toList();
        if (kept.isEmpty()) {
            return List.of();
        }
        return filledIn(
                matchVectors.findForSchedules(kept, embeddings.model()), missing -> indexer.index(userId, missing));
    }

    private List<ScheduleMeaningVector> categorizedMeaningVectors(
            UUID userId, ScheduleReference reference, Set<UUID> only, int limit) {
        ScheduleTargetQuery query = new ScheduleTargetQuery(
                null,
                null,
                null,
                reference.allDay(),
                reference.anchor(OffsetDateTime.now(clock)),
                limit,
                only,
                Set.of(),
                timezones.timezoneOf(userId));
        List<ScheduleMatchVector> stored = matchVectors.findForTargets(userId, query, embeddings.model());
        return filledIn(stored, missing -> indexer.index(userId, missing));
    }

    /**
     * 함께하는 일정의 벡터 — 소유자 일정의 것이다. 종일·할 일 조건을 걸고, <b>메모를 가린 일정은 뺀다</b>(벡터에 메모가 들어
     * 있어 가린 글로 찾히게 된다). 빈 벡터는 소유자의 글로 뜬다.
     */
    private List<ScheduleMeaningVector> sharedMeaningVectors(
            UUID userId, ScheduleReference reference, boolean todosOnly) {
        Map<UUID, UUID> ownerOf = shared.editableBy(userId).stream()
                .filter(target -> !target.memoHidden())
                .filter(target -> !todosOnly || target.todo())
                .filter(target -> reference.allDay() == null || target.seen().allDay() == reference.allDay())
                .collect(Collectors.toMap(
                        target -> target.seen().id(), target -> target.seen().userId()));
        if (ownerOf.isEmpty()) {
            return List.of();
        }
        List<ScheduleMatchVector> stored = matchVectors.findForSchedules(ownerOf.keySet(), embeddings.model());
        return filledIn(stored, missing -> {
            Map<UUID, float[]> filled = new java.util.HashMap<>();
            missing.stream()
                    .collect(Collectors.groupingBy(ownerOf::get))
                    .forEach((ownerId, ids) -> filled.putAll(indexer.index(ownerId, ids)));
            return filled;
        });
    }

    /** 저장된 벡터에, 빈 것은 앞에서부터 {@code lazyFillLimit}건까지 그 자리에서 떠서 채운다. */
    private List<ScheduleMeaningVector> filledIn(
            List<ScheduleMatchVector> stored, Function<List<UUID>, Map<UUID, float[]>> fill) {
        List<UUID> missing = stored.stream()
                .filter(ScheduleMatchVector::missing)
                .limit(lazyFillLimit)
                .map(ScheduleMatchVector::scheduleId)
                .toList();
        Map<UUID, float[]> filled = missing.isEmpty() ? Map.of() : fill.apply(missing);
        List<ScheduleMeaningVector> vectors = new ArrayList<>(stored.size());
        for (ScheduleMatchVector row : stored) {
            float[] vector = row.missing() ? filled.get(row.scheduleId()) : row.vector();
            if (vector != null) {
                vectors.add(new ScheduleMeaningVector(row.scheduleId(), vector));
            }
        }
        return vectors;
    }

    /**
     * 고른 순서를 지킨다. 가까운 순 조회와 같은 조건(살아 있고 가져온 것이 아닌, 장소)을 여기서 다시 건다 — 장소는
     * 잠긴 칸이라 벡터 조회가 걸지 못했다.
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
                // CALENDAR-TABLES-LEGACY: 읽기 전용을 source = 'IMPORTED'로 가른다 — A2에서 schedules.read_only로
                // 바꾼다(calendar-tables-redesign-2026-10-26)
                .filter(schedule -> schedule.source() != ScheduleSource.IMPORTED)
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
        UUID scheduleId = reference.scheduleId();
        Optional<ScheduleAccess> granted = accessOf(userId, scheduleId);
        if (granted.isEmpty() || !granted.get().canEdit()) {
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
                granted.get().isOwner() ? found.get() : found.get().asShared(), todo));
    }

    /**
     * 고른 일정을 이 조치로 바꿀 수 없는 까닭. 끝난 모임의 일정이 먼저다 — 그때는 누구도 바꿀 수 없다. 지우기는 소유자만이라 함께
     * 편집하는 사람에게도 막힌다(함께하는 사람의 지우기는 나가기다). 없거나 볼 수 없으면 빈 값이다.
     */
    @Override
    public Optional<BlockedMatch> refusalOf(UUID userId, UUID scheduleId, ProposalType type) {
        Optional<ScheduleAccess> granted = accessOf(userId, scheduleId);
        if (granted.isEmpty()) {
            return Optional.empty();
        }
        ScheduleAccess seen = granted.get();
        BlockedMatch.Kind kind;
        if (seen.readOnly()) {
            kind = BlockedMatch.Kind.TEAM_ENDED;
        } else if (type == ProposalType.CANCEL && !seen.isOwner()) {
            kind = BlockedMatch.Kind.DELETE_NOT_ALLOWED;
        } else if (!seen.canEdit()) {
            kind = BlockedMatch.Kind.EDIT_NOT_ALLOWED;
        } else {
            return Optional.empty();
        }
        return schedules
                .findByIdAndUserId(scheduleId, seen.ownerId())
                .map(schedule -> BlockedMatch.refused(kind, schedule.title()));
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

    private List<ScheduleTargetCandidate> find(
            UUID userId, ScheduleReference reference, int limit, Set<UUID> onlyCategories, Set<UUID> exceptCategories) {
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        ScheduleTargetQuery query = new ScheduleTargetQuery(
                reference.from(),
                reference.to(),
                reference.location(),
                reference.allDay(),
                anchor,
                limit,
                onlyCategories,
                exceptCategories,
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
    private List<ScheduleTargetCandidate> sharedMatching(
            UUID userId, ScheduleReference reference, int limit, java.util.function.Predicate<Boolean> kind) {
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        String location = loweredLocation(reference);
        List<SharedTargetSchedules.SharedTarget> matching = shared.editableBy(userId).stream()
                .filter(target -> kind.test(target.todo()))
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

    /** 반복 계열은 0 — 그 시작은 첫 회차라 거리로 재면 살아 있는 계열이 밀려난다(벡터 조회와 같다). */
    private static long distance(Schedule schedule, OffsetDateTime anchor) {
        if (schedule.recurrence() != ScheduleRecurrence.NONE) {
            return 0;
        }
        return Math.abs(java.time.Duration.between(anchor, schedule.startAt()).getSeconds());
    }

    /** 원래 날짜가 {@code date}인 회차의 지금 모습(회차 예외 반영). "그거"가 방금 바꾼 회차를 가리킬 때 쓴다. */
    @Override
    public java.util.Optional<ScheduleTargetCandidate.PointedOccurrence> occurrenceOf(
            UUID userId, UUID scheduleId, java.time.LocalDate date) {
        return schedules
                .findByIdAndUserId(scheduleId, userId)
                .filter(schedule -> schedule.recurrence() != ScheduleRecurrence.NONE)
                .flatMap(schedule -> ScheduleOccurrences.of(
                                schedule,
                                timezones.timezoneOf(userId),
                                occurrenceOverrides == null
                                        ? OccurrenceOverrides.none()
                                        : occurrenceOverrides.of(scheduleId))
                        .occurrenceOn(date))
                .map(occurrence -> new ScheduleTargetCandidate.PointedOccurrence(
                        occurrence.originalDate(), occurrence.startAt(), occurrence.endAt(), occurrence.allDay()));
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

    /**
     * 손으로 만든 일정에는 출처가 없다. 그때 출처 항은 0이다 — 앱 안 입력끼리 맞는 것은 양쪽 다 아무 표시가
     * 없다는 뜻뿐이라 점수를 주지 않는다({@code OriginAffinity}). 판정은 질의와 시각이 이끈다.
     */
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
