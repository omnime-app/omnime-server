package com.jaeychoi.omnime.domain.category;

import java.util.Set;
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
    /** 챌린지가 쓰는 반복. 반복하지 않는 챌린지는 없다. */
    private static final Set<String> CHALLENGE_RECURRENCES = Set.of("DAILY", "WEEKLY", "MONTHLY", "YEARLY");

    public ScheduleCategory change(UUID userId, UUID categoryId, CategoryType requested, String recurrence) {
        CategoryType to = requested;
        ScheduleCategory current = categories
                .findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        // 같은 성격으로 바꾸는 것은 아무 일도 아니다. 정리를 돌리면 단계가 메모로 옮겨지는 일이 공짜로 일어난다.
        if (current.type() == to) {
            return current;
        }

        // 모르는 반복은 조용히 넘기지 않는다. 옮길 일정이 없으면 쓰이지 않고 지나가고, 있으면 반복으로 풀다가
        // 500이 났다 — 같은 입력이 일정 수에 따라 성공과 서버 오류로 갈렸다.
        if (to == CategoryType.CHALLENGE && recurrence != null && !CHALLENGE_RECURRENCES.contains(recurrence)) {
            throw new InvalidChallengeRecurrenceException(recurrence);
        }

        CategoryTypeChangeEffects effects = plan.preview(userId, categoryId, current.type(), to);
        if (effects.blocksChangeTo(to)) {
            throw new ShiftTypeChangeHasSchedulesException(categoryId);
        }
        if (effects.needsRecurrence() && recurrence == null) {
            throw new RecurrenceRequiredException(to);
        }

        plan.apply(userId, categoryId, current.type(), to, recurrence);
        return categories.save(current.withType(to));
    }
}
