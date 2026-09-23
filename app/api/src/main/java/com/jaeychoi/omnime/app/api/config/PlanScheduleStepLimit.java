package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.ResolveUserPlan;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleStepLimit;

import lombok.RequiredArgsConstructor;

/**
 * 한 일정의 하위 작업 수를 요금제에서 읽는다. 앱도 같은 값을 {@code /me/plan}으로 받아 미리 막는다 —
 * 판정이 {@link ResolveUserPlan} 한 곳을 지나야 화면과 저장이 같은 수로 막는다. {@link PlanCategoryLimit}와
 * 같은 꼴이다.
 */
@RequiredArgsConstructor
public class PlanScheduleStepLimit implements ScheduleStepLimit {

    private final ResolveUserPlan plans;

    @Override
    public int maxStepsFor(UUID userId) {
        return plans.of(userId).limits().maxStepsPerSchedule();
    }
}
