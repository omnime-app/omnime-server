package com.jaeychoi.omnime.domain.category;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 종류의 성격을 바꾸고 그 종류의 일정을 함께 정리한다.
 *
 * <p>성격만 바꾸고 일정을 두면 화면과 표가 어긋난다 — 성격은 할 일인데 반복이 살아 있고, 단계가
 * 어느 화면에서도 보이지 않는 채로 남는다.
 */
@RequiredArgsConstructor
public class ChangeCategoryType {

    private final ScheduleCategoryRepository categories;
    private final CategoryTypeChangePlan plan;

    /**
     * @param recurrence 챌린지로 갈 때만 쓴다. 그 밖에는 {@code null}이다
     */
    public ScheduleCategory change(UUID userId, UUID categoryId, CategoryType to, String recurrence) {
        ScheduleCategory current = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        // 같은 성격으로 바꾸는 것은 아무 일도 아니다. 정리를 돌리면 단계가 메모로 옮겨지는 일이 공짜로 일어난다.
        if (current.type() == to) {
            return current;
        }

        CategoryTypeChangeEffects effects = plan.preview(userId, categoryId, current.type(), to);
        if (effects.needsRecurrence() && recurrence == null) {
            throw new RecurrenceRequiredException(to);
        }

        plan.apply(userId, categoryId, current.type(), to, recurrence);
        return categories.save(current.applying(new CategoryUpdate(null, null, to)));
    }
}
