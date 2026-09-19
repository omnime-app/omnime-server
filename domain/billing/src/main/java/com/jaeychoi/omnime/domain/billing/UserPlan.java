package com.jaeychoi.omnime.domain.billing;

import java.time.Instant;

/**
 * 한 사람의 지금 요금제.
 *
 * @param plan 요금제
 * @param limits 그 요금제의 상한. 광고 제거는 요금제와 따로 살 수 있어 {@link #adFree()}가 따로 본다
 * @param source 왜 이 요금제인지
 * @param expiresAt 이 요금제가 끝나는 시각. 무료면 없다
 * @param adFree 광고를 보이지 않는가 — 요금제가 광고 없음이거나 광고 제거를 샀으면 참
 */
public record UserPlan(PlanId plan, PlanLimits limits, PlanSource source, Instant expiresAt, boolean adFree) {

    public static UserPlan free(PlanLimits limits) {
        return new UserPlan(PlanId.FREE, limits, PlanSource.DEFAULT, null, limits.adFree());
    }
}
