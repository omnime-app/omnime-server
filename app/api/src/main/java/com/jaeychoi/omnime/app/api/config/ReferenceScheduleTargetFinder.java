package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchVector;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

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

    /** 의미 벡터 없이 가까운 것만 찾는 조회(시험). */
    ReferenceScheduleTargetFinder(
            ScheduleRepository schedules,
            ScheduleCategoryRepository categories,
            ScheduleCompletions completions,
            UserTimezoneResolver timezones,
            Clock clock) {
        this(schedules, categories, completions, timezones, clock, null, null, null, 0);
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
            int lazyFillLimit) {
        this.schedules = schedules;
        this.categories = categories;
        this.completions = completions;
        this.timezones = timezones;
        this.clock = clock;
        this.matchVectors = matchVectors;
        this.indexer = indexer;
        this.embeddings = embeddings;
        this.lazyFillLimit = lazyFillLimit;
    }

    @Override
    public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
        return find(userId, reference, limit, Set.of(), Set.of());
    }

    /**
     * 작업 성격 카테고리의 일정만. <b>종류는 조회 조건으로 건다</b> — 상한만큼 꺼낸 뒤에 거르면 작업 일정이
     * 상한 밖으로 밀려 있을 때 하나도 남지 않고, 일정마다 카테고리를 되짚는 조회가 후보 수만큼 더 난다.
     */
    @Override
    public List<ScheduleTargetCandidate> findTaskCandidates(UUID userId, ScheduleReference reference, int limit) {
        Set<UUID> taskCategories = taskCategoriesOf(userId);
        if (taskCategories.isEmpty()) {
            return List.of();
        }
        return find(userId, reference, limit, taskCategories, Set.of());
    }

    /**
     * 작업이 <b>아닌</b> 일정. 카테고리가 없는 일정도 여기 든다. 작업 카테고리가 하나도 없으면 전부가 작업 아닌
     * 일정이다.
     */
    @Override
    public List<ScheduleTargetCandidate> findNonTaskCandidates(UUID userId, ScheduleReference reference, int limit) {
        return find(userId, reference, limit, Set.of(), taskCategoriesOf(userId));
    }

    /**
     * 기간은 보지 않고(날짜를 말하지 않은 요청의 조회다) 종일·종류 조건은 건다. 빈 벡터는 앞에서부터
     * {@code lazyFillLimit}건까지 그 자리에서 뜬다 — 방금 만든 일정이 커밋 뒤 뜨기를 아직 못 마쳤을 수 있다.
     */
    @Override
    public List<ScheduleMeaningVector> findMeaningVectors(
            UUID userId, ScheduleReference reference, boolean tasksOnly, int limit) {
        if (matchVectors == null) {
            return List.of();
        }
        Set<UUID> only = Set.of();
        if (tasksOnly) {
            only = taskCategoriesOf(userId);
            if (only.isEmpty()) {
                return List.of();
            }
        }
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
        List<UUID> missing = stored.stream()
                .filter(ScheduleMatchVector::missing)
                .limit(lazyFillLimit)
                .map(ScheduleMatchVector::scheduleId)
                .toList();
        Map<UUID, float[]> filled = missing.isEmpty() ? Map.of() : indexer.index(userId, missing);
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
        String location = reference.location() == null || reference.location().isBlank()
                ? null
                : reference.location().strip().toLowerCase(Locale.ROOT);
        Map<UUID, Schedule> byId = schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE)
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
        return views.stream()
                .map(view -> toCandidate(view, completed.contains(view.id())))
                .toList();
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
        return views.stream()
                .map(view -> toCandidate(view, completed.contains(view.id())))
                .toList();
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
        List<UUID> todos = views.stream()
                .filter(view -> !view.recurring())
                .filter(view -> view.categoryId() != null && todoCategories.contains(view.categoryId()))
                .map(ScheduleTargetView::id)
                .toList();
        return todos.isEmpty() ? Set.of() : completions.completedAmong(todos);
    }

    private Set<UUID> taskCategoriesOf(UUID userId) {
        return categoriesOf(userId, CategoryType.TASK);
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
    private static ScheduleTargetCandidate toCandidate(ScheduleTargetView view, boolean completed) {
        return new ScheduleTargetCandidate(
                view.id(),
                view.title(),
                view.description(),
                view.startAt(),
                view.endAt(),
                view.allDay(),
                InterpretationOrigin.of(view.sourcePlatform(), view.sourceRoomId()),
                view.recurring(),
                completed);
    }
}
