package com.jaeychoi.omnime.domain.billing;

import java.util.EnumMap;
import java.util.Map;

/**
 * 요금제마다의 상한. 값은 설정에서 온다 — 상한을 바꾸는 것은 배포가 아니라 운영의 일이다.
 *
 * <p><b>모든 요금제의 값이 있어야 만들어진다.</b> 하나라도 빠지면 그 요금제의 사용자가 조회하는 순간
 * 터지는데, 기동에서 터지는 편이 훨씬 싸다.
 */
public final class PlanCatalog {

    private final Map<PlanId, PlanLimits> limits;

    public PlanCatalog(Map<PlanId, PlanLimits> limits) {
        EnumMap<PlanId, PlanLimits> copy = new EnumMap<>(PlanId.class);
        copy.putAll(limits);
        for (PlanId plan : PlanId.values()) {
            if (!copy.containsKey(plan)) {
                throw new IllegalArgumentException("plan limits missing for " + plan.key());
            }
        }
        this.limits = copy;
    }

    public PlanLimits limitsOf(PlanId plan) {
        return limits.get(plan);
    }
}
