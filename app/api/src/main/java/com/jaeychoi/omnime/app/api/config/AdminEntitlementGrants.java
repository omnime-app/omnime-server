package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.billing.UserEntitlementGrants;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.grant.GrantEntitlement;
import com.jaeychoi.omnime.domain.billing.grant.InvalidEntitlementGrantException;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;

import lombok.RequiredArgsConstructor;

/**
 * {@code domain:admin}이 권한을 주고 거두는 자리를 {@code domain:billing}에 엮는다. 두 도메인을 함께 아는 곳이
 * 여기뿐이다. 기한·이유의 검증은 billing 쪽({@link GrantEntitlement})이 한다.
 */
@RequiredArgsConstructor
class AdminEntitlementGrants implements UserEntitlementGrants {

    private final GrantEntitlement grantEntitlement;
    private final EntitlementGrantRepository grants;
    private final Clock clock;

    @Override
    public Optional<UUID> grant(UUID adminId, UUID userId, String entitlement, Instant endsAt, String reason) {
        return grantEntitlement
                .grant(adminId, userId, entitlementOf(entitlement), endsAt, reason)
                .map(EntitlementGrant::id);
    }

    @Override
    public boolean revoke(UUID userId, UUID grantId) {
        return grants.revoke(userId, grantId, clock.instant());
    }

    private static Entitlement entitlementOf(String value) {
        try {
            return Entitlement.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidEntitlementGrantException("PLUS 또는 AD_FREE만 줄 수 있어요: " + value);
        }
    }
}
