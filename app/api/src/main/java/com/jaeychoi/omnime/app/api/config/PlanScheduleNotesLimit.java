package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.schedule.notes.ScheduleNotesLimit;

import lombok.RequiredArgsConstructor;

/**
 * 일정 메모의 글자 수를 소유자의 요금제에서 읽는다. 앱도 같은 값을 {@code /me/plan}으로 받아 미리 알린다 — 판정이
 * {@link ResolveUserPlan} 한 곳을 지나야 화면과 저장이 같은 수로 막는다. {@link PlanScheduleStepLimit}와 같은 꼴이다.
 */
@RequiredArgsConstructor
public class PlanScheduleNotesLimit implements ScheduleNotesLimit {

    private final ResolveUserPlan plans;

    @Override
    public int maxNotesFor(UUID ownerId) {
        return plans.of(ownerId).limits().maxNotesLength();
    }
}
