package com.jaeychoi.omnime.domain.admin.billing;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * 권한을 실제로 주고 거두는 자리. 권한은 {@code domain:billing}의 것이고 {@code domain:admin}은 그것을 알지
 * 못하므로, 엮는 일은 {@code app:api}가 한다(사용량 초기화와 같은 방식).
 */
public interface UserEntitlementGrants {

    /**
     * @param entitlement {@code PLUS} 또는 {@code AD_FREE}
     * @return 준 권한의 ID. 없거나 탈퇴한 회원이면 빈 값
     */
    Optional<UUID> grant(UUID adminId, UUID userId, String entitlement, Instant endsAt, String reason);

    /** 이 회원의 아직 살아 있는 권한이면 거두고 참. 없으면 거짓이다. */
    boolean revoke(UUID userId, UUID grantId);
}
