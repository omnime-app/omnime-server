package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.List;
import java.util.UUID;

/**
 * 사용자가 제안을 수락하며 고른 것들.
 *
 * <p>AI는 이 값들을 알 수 없다. 카테고리는 사용자의 것이고, 미리 알림은 사용자가 언제 알림을 받고
 * 싶은지에 대한 취향이라 입력 문장에서 읽어낼 수 있는 사실이 아니다. 그래서 초안({@link
 * ScheduleDraft})이 아니라 수락 시점에만 정해진다.
 *
 * <p>두 값을 낱개 인자로 늘어놓지 않는 이유는 앞으로도 "수락하며 고르는 것"이 더 늘기 때문이다. 늘
 * 때마다 {@link ConfirmedScheduleCreator}까지 서명이 함께 흔들리는 것을 막는다.
 */
public record ScheduleAcceptChoices(UUID categoryId, List<Integer> reminderMinutesBeforeList) {

    public ScheduleAcceptChoices {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
    }

    /** 아무것도 고르지 않은 수락. 무카테고리에 알림 없는 일정은 예외 상황이 아니라 정상 상태다. */
    public static ScheduleAcceptChoices none() {
        return new ScheduleAcceptChoices(null, List.of());
    }

    public static ScheduleAcceptChoices ofCategory(UUID categoryId) {
        return new ScheduleAcceptChoices(categoryId, List.of());
    }
}
