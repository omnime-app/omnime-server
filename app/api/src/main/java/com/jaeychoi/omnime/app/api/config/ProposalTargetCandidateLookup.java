package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 제안이 가리키거나 내민 일정을 모은다 — 고를 후보, 비슷한 일정, 그리고 대상. {@code domain:interpretation}과
 * {@code domain:schedule}을 엮는 자리라 {@code app:api}에 둔다 — 제안은 일정 id만 들고 있고 화면은 제목과 시각,
 * 종류가 필요하다.
 *
 * <p>목록 전체분을 <b>한 번에</b> 읽는다. 일정은 조회 하나, 카테고리는 사용자 목록 하나다. 후보마다 한 건씩
 * 읽으면 인박스 한 번이 N+1이 된다.
 *
 * <p>지워진 일정은 결과에서 빠질 뿐 오류가 아니다. 링크에 {@code ON DELETE CASCADE}가 걸려 있어 보통은
 * 링크부터 사라지지만, 사이에 지워진 경우까지 목록을 실패시킬 이유는 없다.
 */
@RequiredArgsConstructor
public class ProposalTargetCandidateLookup {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryRepository categories;
    private final ScheduleCompletions completions;

    /** 키는 제안 id다. 가리키거나 내민 일정이 하나도 없는 제안은 키가 없다 — {@link Targets#NONE}으로 읽는다. */
    public Map<UUID, Targets> targetsByProposal(UUID userId, Collection<ScheduleProposal> proposals) {
        Collection<UUID> scheduleIds = proposals.stream()
                .flatMap(ProposalTargetCandidateLookup::idsOf)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Schedule> byId = schedules.findAllByIdInAndUserId(scheduleIds, userId).stream()
                .collect(Collectors.toMap(Schedule::id, Function.identity()));
        Map<UUID, CategoryType> kinds = categories.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(ScheduleCategory::id, ScheduleCategory::type));
        Set<UUID> completed = completedTodos(byId.values(), kinds);
        return proposals.stream()
                .filter(proposal -> idsOf(proposal).findAny().isPresent())
                .collect(Collectors.toMap(
                        ScheduleProposal::id,
                        proposal -> new Targets(
                                candidatesOf(proposal.targetCandidateIds(), byId, kinds, completed),
                                candidatesOf(proposal.targetSearch().weakCandidateIds(), byId, kinds, completed),
                                proposal.targetScheduleIds().stream()
                                        .map(byId::get)
                                        .filter(Objects::nonNull)
                                        .anyMatch(ProposalTargetCandidateLookup::recurring))));
    }

    private static Stream<UUID> idsOf(ScheduleProposal proposal) {
        return Stream.of(
                        proposal.targetCandidateIds(),
                        proposal.targetSearch().weakCandidateIds(),
                        proposal.targetScheduleIds())
                .flatMap(List::stream);
    }

    /** <b>제안이 정한 순서</b>대로. 지워진 일정은 빠진다. */
    private static List<Candidate> candidatesOf(
            List<UUID> ids, Map<UUID, Schedule> byId, Map<UUID, CategoryType> kinds, Set<UUID> completed) {
        return ids.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(schedule -> new Candidate(
                        schedule,
                        schedule.categoryId() == null ? null : kinds.get(schedule.categoryId()),
                        completed.contains(schedule.id())))
                .toList();
    }

    /** 해낸 할 일 — 회차가 하나뿐인 할 일(TODO 종류)에 완료 기록이 있는 것. 대상 찾기가 낮추는 기준과 같다. */
    private Set<UUID> completedTodos(Collection<Schedule> found, Map<UUID, CategoryType> kinds) {
        List<UUID> todos = found.stream()
                .filter(schedule -> !recurring(schedule))
                .filter(schedule ->
                        schedule.categoryId() != null && kinds.get(schedule.categoryId()) == CategoryType.TODO)
                .map(Schedule::id)
                .toList();
        return todos.isEmpty() ? Set.of() : completions.completedAmong(todos);
    }

    private static boolean recurring(Schedule schedule) {
        return schedule.recurrence() != ScheduleRecurrence.NONE;
    }

    /**
     * 한 제안이 가리키거나 내민 일정들.
     *
     * @param candidates 고를 후보. 서버가 하나를 정하지 못했을 때만 차 있다
     * @param weakCandidates 문턱에 못 미친 비슷한 일정. 못 찾았을 때만 차 있다
     * @param targetRecurring 정해진 대상 중 반복 계열이 있는지. 바꾸면 모든 회차가 함께 바뀐다
     */
    public record Targets(List<Candidate> candidates, List<Candidate> weakCandidates, boolean targetRecurring) {

        public static final Targets NONE = new Targets(List.of(), List.of(), false);
    }

    /**
     * 일정과 그 종류, 해낸 할 일인지. 종류가 없는 일정이면 {@code categoryKind}가 비어 있다.
     *
     * @param completed 회차가 하나뿐인 할 일에 완료 기록이 있는지. 앱이 줄 설명에 "완료"를 붙인다
     */
    public record Candidate(Schedule schedule, CategoryType categoryKind, boolean completed) {}
}
