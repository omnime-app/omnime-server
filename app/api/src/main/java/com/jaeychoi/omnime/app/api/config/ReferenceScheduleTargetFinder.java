package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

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
@RequiredArgsConstructor
final class ReferenceScheduleTargetFinder implements ScheduleTargetFinder {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryRepository categories;
    private final Clock clock;

    @Override
    public List<ScheduleTargetCandidate> findCandidates(UUID userId, ScheduleReference reference, int limit) {
        OffsetDateTime anchor = reference.anchor(OffsetDateTime.now(clock));
        ScheduleTargetQuery query = new ScheduleTargetQuery(
                reference.from(), reference.to(), reference.location(), reference.allDay(), anchor, limit);
        return schedules.findTargetCandidates(userId, query).stream()
                .map(ReferenceScheduleTargetFinder::toCandidate)
                .toList();
    }

    /**
     * 손으로 만든 일정에는 출처가 없다. 그때 출처 항은 "앱 안 입력끼리"라는 약한 가산점이 되고,
     * 판정은 질의와 시각이 이끈다.
     */
    /**
     * 작업 성격 카테고리의 일정만. 후보는 많아야 조회 상한(20)이라 일정마다 카테고리를 되짚어도 싸다 — 조회
     * 질의에 조건을 더하면 모든 변경·취소가 지나는 질의가 흔들린다.
     */
    @Override
    public List<ScheduleTargetCandidate> findTaskCandidates(UUID userId, ScheduleReference reference, int limit) {
        Set<UUID> taskCategories = categories.findAllByUserId(userId).stream()
                .filter(category -> category.type() == CategoryType.TASK)
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
        if (taskCategories.isEmpty()) {
            return List.of();
        }
        return findCandidates(userId, reference, limit).stream()
                .filter(candidate -> schedules
                        .findByIdAndUserId(candidate.scheduleId(), userId)
                        .map(schedule ->
                                schedule.categoryId() != null && taskCategories.contains(schedule.categoryId()))
                        .orElse(false))
                .toList();
    }

    private static ScheduleTargetCandidate toCandidate(ScheduleTargetView view) {
        return new ScheduleTargetCandidate(
                view.id(),
                view.title(),
                view.description(),
                view.startAt(),
                InterpretationOrigin.of(view.sourcePlatform(), view.sourceRoomId()),
                view.recurring());
    }
}
