package com.jaeychoi.omnime.domain.billing.grant;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;

/**
 * 관리자가 기한을 정해 준 권한. 결제 문제로 들어온 문의를 풀 때 쓴다 — 예: 결제는 됐는데 반영이 늦은 사람,
 * 장애로 쓰지 못한 기간을 돌려주는 경우.
 *
 * <p><b>끝나는 때가 반드시 있다.</b> 끝이 없는 무료 Plus는 사람이 잊는 순간 영구가 된다.
 *
 * @param revokedAt 관리자가 거둔 시각. 거두지 않았으면 없다
 */
public record EntitlementGrant(
        UUID id,
        UUID userId,
        Entitlement entitlement,
        Instant startsAt,
        Instant endsAt,
        String reason,
        UUID grantedBy,
        Instant revokedAt) {

    public boolean activeAt(Instant now) {
        return revokedAt == null && !now.isBefore(startsAt) && now.isBefore(endsAt);
    }
}
