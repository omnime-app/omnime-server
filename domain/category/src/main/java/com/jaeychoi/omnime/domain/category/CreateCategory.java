package com.jaeychoi.omnime.domain.category;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateCategory {

    /**
     * {@code sortOrder}로 쓸 수 있는 자리 수. <b>요금제 한도가 아니다.</b>
     *
     * <p>자리는 "같은 번호를 둘이 못 잡게" 하는 장치일 뿐이라 요금제와 무관하게 넉넉히 둔다. 자리 수를 곧
     * 한도로 쓰면 구독이 끝난 사람의 자리가 30에서 5로 줄어드는데, 이미 12번을 쓰는 카테고리가 규칙 밖에
     * 놓인다 — 조회·수정·삭제가 전부 그 상태를 만난다.
     *
     * <p>DB 제약 {@code ck_schedule_categories_slot_range}(0~255)와 같은 값이어야 한다. 전에는 코드가 50, DB가 20이라 Plus
     * 30의 21번째가 DB 오류로 떨어졌다(2026-10-31, Plus 200에 맞춰 함께 넓힘).
     */
    public static final int MAX_SORT_SLOTS = 256;

    private final ScheduleCategoryRepository categories;
    private final CategoryLimit limit;

    /**
     * <b>자리는 DB가 잡고, 한도는 여기서 센다.</b>
     *
     * <p>자리는 {@code (user_id, sort_order)} 유니크 제약이 지킨다. 같은 자리를 두 요청이 잡으면 DB가 한쪽을
     * 거절하므로 번호가 겹치지 않는다. 비어 있는 가장 앞 자리를 고르는 이유는 삭제 때문이다 — 개수로 번호를
     * 매기면 가운데를 지운 뒤 다음 생성이 이미 쓰이는 번호를 집는다.
     *
     * <p>한도는 저장 직전에 견준다. 동시에 들어온 요청으로 한 개를 넘길 수는 있지만, 이것은 돈이 걸린 자리가
     * 아니라 정리의 문제다 — 연동 수·방 수와 같은 성격으로 다룬다.
     */
    public ScheduleCategory create(UUID userId, NewCategory input) {
        if (categories.existsByUserIdAndName(userId, input.name())) {
            throw new CategoryNameAlreadyExistsException(input.name());
        }

        List<ScheduleCategory> existing = categories.findAllByUserId(userId);
        requireRoom(userId, existing);

        int sortOrder = firstFreeSortOrder(userId, existing);
        ScheduleCategory category =
                ScheduleCategory.createUserCategory(userId, input.name(), input.color(), input.type(), sortOrder);
        return categories.save(category);
    }

    /**
     * <b>가지고 있는 전부를 센다.</b> 심어 준 다섯도 이름·색·성격을 바꿀 수 있어 그 사람의 종류이고,
     * 목록에 다섯 줄이 보이는데 더 만들어지면 세는 규칙이 화면과 어긋난다.
     */
    private void requireRoom(UUID userId, List<ScheduleCategory> existing) {
        if (existing.size() >= limit.maxCategoriesFor(userId)) {
            throw new CategoryLimitExceededException(userId);
        }
    }

    private int firstFreeSortOrder(UUID userId, List<ScheduleCategory> existing) {
        Set<Integer> taken = existing.stream().map(ScheduleCategory::sortOrder).collect(Collectors.toSet());
        for (int slot = 0; slot < MAX_SORT_SLOTS; slot++) {
            if (!taken.contains(slot)) {
                return slot;
            }
        }
        throw new CategoryLimitExceededException(userId);
    }
}
