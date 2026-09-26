package com.jaeychoi.omnime.app.api.config;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.schedule.port.DeadlineCategories;

import lombok.RequiredArgsConstructor;

/**
 * 마감을 쓰는 성격은 <b>할 일</b>과 <b>단계 있는 할 일</b> 둘이다.
 *
 * <p><b>챌린지는 여기 없다.</b> 놓친 회차는 지나간 것이지 오늘로 넘어오지 않는다(설계 12-6) — 넣으면
 * 며칠 빠뜨린 사람의 예정 탭이 지난 회차로 덮인다.
 *
 * <p><b>기념일도 없다.</b> 오는 것이지 해낼 것이 아니라 밀릴 수가 없다.
 *
 * <p>{@code domain:schedule}과 {@code domain:category}를 함께 아는 곳은 {@code app:api}뿐이라 여기에
 * 둔다 — {@link OwnedScheduleCategoryChecker}와 같은 꼴이다.
 */
@RequiredArgsConstructor
final class TodoCategoryIds implements DeadlineCategories {

    private static final Set<CategoryType> WITH_DEADLINE = Set.of(CategoryType.TODO);

    /** 함께하는 일정이 밀린 일에 드는지는 소유자 종류의 성격 이름으로 가른다 — 같은 기준을 이름으로. */
    static Set<String> typeNames() {
        return WITH_DEADLINE.stream().map(CategoryType::name).collect(Collectors.toSet());
    }

    private final ScheduleCategoryRepository categories;

    @Override
    public Set<UUID> idsFor(UUID userId) {
        return categories.findAllByUserId(userId).stream()
                .filter(category -> WITH_DEADLINE.contains(category.type()))
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
    }
}
