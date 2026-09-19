package com.jaeychoi.omnime.domain.billing.grant;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 관리자가 기한을 정해 권한을 준다. 지금부터 {@code endsAt}까지다.
 *
 * <p><b>한 번에 1년까지.</b> 문의 대응으로 주는 것이라 그보다 길 까닭이 없고, 길게 주는 실수는 알아채기
 * 어렵다. 이유는 반드시 적는다 — 나중에 "이 사람은 왜 Plus인가"에 답할 곳이 이것뿐이다.
 */
@RequiredArgsConstructor
public class GrantEntitlement {

    public static final Duration LONGEST = Duration.ofDays(366);

    private final EntitlementGrantRepository grants;
    private final Clock clock;

    /** @return 준 권한. 없거나 탈퇴한 회원이면 빈 값 */
    public Optional<EntitlementGrant> grant(
            UUID adminId, UUID userId, Entitlement entitlement, Instant endsAt, String reason) {
        Instant now = clock.instant();
        if (endsAt == null || !endsAt.isAfter(now)) {
            throw new InvalidEntitlementGrantException("끝나는 때는 지금보다 뒤여야 해요");
        }
        if (endsAt.isAfter(now.plus(LONGEST))) {
            throw new InvalidEntitlementGrantException("한 번에 1년까지 줄 수 있어요");
        }
        if (reason == null || reason.isBlank()) {
            throw new InvalidEntitlementGrantException("이유를 적어 주세요");
        }
        EntitlementGrant grant = new EntitlementGrant(
                UuidV7.generate(now), userId, entitlement, now, endsAt, reason.strip(), adminId, null);
        return grants.save(grant) ? Optional.of(grant) : Optional.empty();
    }
}
