package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import com.jaeychoi.omnime.domain.billing.PlanLimits;
import com.jaeychoi.omnime.domain.billing.UserPlan;

/**
 * 한 사람의 요금제. 내 요금제 조회와 구매 직후 응답이 같은 모양을 준다 — 앱은 산 직후 받은 이것으로 바로
 * 화면을 바꾼다.
 *
 * @param plan {@code free} 또는 {@code plus}
 * @param source {@code DEFAULT}(아무것도 사지 않음), {@code SUBSCRIPTION}, {@code GRANT}(관리자가 줌)
 * @param expiresAt 이 요금제가 끝나는 시각. 무료면 없다
 * @param purchasable 지금 파는 상품이 있는지. 거짓이면 앱은 결제 화면을 그리지 않는다
 */
public record PlanResponse(
        String plan, String source, Instant expiresAt, boolean adFree, boolean purchasable, Limits limits) {

    static PlanResponse from(UserPlan plan, boolean purchasable) {
        return new PlanResponse(
                plan.plan().key(),
                plan.source().name(),
                plan.expiresAt(),
                plan.adFree(),
                purchasable,
                Limits.from(plan.limits()));
    }

    /** 음성 두 값은 앱이 막는다. 녹음은 서버로 오지 않는다. */
    public record Limits(
            int monthlyInterpretations,
            int maxIntegrations,
            int maxRoomsPerIntegration,
            int voiceSeconds,
            int voiceCharacters) {

        static Limits from(PlanLimits limits) {
            return new Limits(
                    limits.monthlyInterpretations(),
                    limits.maxIntegrations(),
                    limits.maxRoomsPerIntegration(),
                    limits.voiceSeconds(),
                    limits.voiceCharacters());
        }
    }
}
