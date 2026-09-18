package com.jaeychoi.omnime.domain.billing;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 이 사람이 지금 어느 요금제인지 정하는 <b>유일한 자리</b>.
 *
 * <p>해석 수·연동 수·방 수를 막는 자리도, 앱에 요금제를 알려 주는 자리도 모두 이것을 본다. 두 곳이 따로
 * 판정하면 "화면은 Plus라는데 막힌다"가 난다.
 *
 * <p>지금은 모두가 무료다. 구매를 기록하는 곳이 생기면 그것을 여기서 읽는다 — 부르는 쪽은 바뀌지 않는다.
 */
@RequiredArgsConstructor
public class ResolveUserPlan {

    private final PlanCatalog catalog;

    public UserPlan of(UUID userId) {
        return UserPlan.free(catalog.limitsOf(PlanId.FREE));
    }
}
