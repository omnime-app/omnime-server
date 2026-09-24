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
 * <p>{@code targetScheduleIds}는 예외다 — AI가 몰라서가 아니라 <b>후보가 둘 이상이라 하나를 고르지
 * 못해서</b> 사용자에게 넘어온 값이다. 그래도 "수락하며 고른 것"이라는 성질은 같아 여기에 둔다.
 * 여러 개를 고를 수 있고, 고른 대상 전부에 같은 명령이 적용된다.
 *
 * <p>두 값을 낱개 인자로 늘어놓지 않는 이유는 앞으로도 "수락하며 고르는 것"이 더 늘기 때문이다. 늘
 * 때마다 {@link ConfirmedScheduleCreator}까지 서명이 함께 흔들리는 것을 막는다.
 *
 * <p>{@code stepTitles}는 하위 작업을 더하는 제안에서 <b>자리가 모자라</b> 사용자가 넣을 줄을 고른 것이다.
 * 비어 있으면 내놓은 줄 전부다.
 */
public record ScheduleAcceptChoices(
        UUID categoryId,
        List<Integer> reminderMinutesBeforeList,
        List<UUID> targetScheduleIds,
        List<String> stepTitles,
        /**
         * 찾을 때와 지금 대상의 시각이 다르면 반영하지 말고 알려 달라는 뜻. <b>새 앱만 참으로 보낸다</b> — 옛 앱은 그
         * 오류를 모르므로 보내지 않고, 그러면 지금처럼 반영된다.
         */
        boolean checkStale) {

    public ScheduleAcceptChoices {
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(reminderMinutesBeforeList);
        targetScheduleIds = targetScheduleIds == null ? List.of() : List.copyOf(targetScheduleIds);
        stepTitles = stepTitles == null ? List.of() : List.copyOf(stepTitles);
    }

    public ScheduleAcceptChoices(
            UUID categoryId, List<Integer> reminderMinutesBeforeList, List<UUID> targetScheduleIds) {
        this(categoryId, reminderMinutesBeforeList, targetScheduleIds, List.of());
    }

    public ScheduleAcceptChoices(
            UUID categoryId,
            List<Integer> reminderMinutesBeforeList,
            List<UUID> targetScheduleIds,
            List<String> stepTitles) {
        this(categoryId, reminderMinutesBeforeList, targetScheduleIds, stepTitles, false);
    }

    /** 아무것도 고르지 않은 수락. 무카테고리에 알림 없는 일정은 예외 상황이 아니라 정상 상태다. */
    public static ScheduleAcceptChoices none() {
        return new ScheduleAcceptChoices(null, List.of(), List.of());
    }

    public static ScheduleAcceptChoices ofCategory(UUID categoryId) {
        return new ScheduleAcceptChoices(categoryId, List.of(), List.of());
    }

    /** 후보 중에서 고른 대상들. 서버가 정하지 못했을 때만 실려 온다. */
    public static ScheduleAcceptChoices ofTargets(UUID... targetScheduleIds) {
        return new ScheduleAcceptChoices(null, List.of(), List.of(targetScheduleIds));
    }
}
