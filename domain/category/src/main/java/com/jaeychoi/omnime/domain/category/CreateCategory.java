package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateCategory {

    /** 기본 4개를 포함한 사용자당 최대 카테고리 수. */
    private static final int MAX_CATEGORIES_PER_USER = 20;

    private final ScheduleCategoryRepository categories;

    /**
     * <b>상한은 세는 것이 아니라 자리를 잡는 것으로 지킨다.</b> 세고 나서 저장하면, 동시에 들어온
     * 여섯 요청이 모두 "아직 18개"를 보고 모두 저장해 24개가 된다 — 판정과 저장 사이가 비어 있어서다.
     *
     * <p>대신 {@code sortOrder}를 0부터 {@code MAX_CATEGORIES_PER_USER} 직전까지의 <b>자리 번호</b>로
     * 쓴다. {@code (user_id, sort_order)}에 유니크 제약이 있으므로 같은 자리를 두 요청이 잡으면 DB가
     * 한쪽을 거절하고, 자리가 20개뿐이니 행도 20개를 넘을 수 없다. 판정을 DB가 한다.
     *
     * <p>비어 있는 가장 앞 자리를 고르는 이유는 삭제 때문이다. 개수로 번호를 매기면 가운데를 지운 뒤
     * 다음 생성이 이미 쓰이는 번호를 집는다.
     */
    public ScheduleCategory create(UUID userId, NewCategory input) {
        if (categories.existsByUserIdAndName(userId, input.name())) {
            throw new CategoryNameAlreadyExistsException(input.name());
        }

        int sortOrder = firstFreeSortOrder(userId);
        ScheduleCategory category = ScheduleCategory.createUserCategory(userId, input.name(), input.color(), sortOrder);
        return categories.save(category);
    }

    private int firstFreeSortOrder(UUID userId) {
        List<ScheduleCategory> existing = categories.findAllByUserId(userId);
        Set<Integer> taken = existing.stream().map(ScheduleCategory::sortOrder).collect(Collectors.toSet());
        for (int slot = 0; slot < MAX_CATEGORIES_PER_USER; slot++) {
            if (!taken.contains(slot)) {
                return slot;
            }
        }
        throw new CategoryLimitExceededException(userId);
    }
}
