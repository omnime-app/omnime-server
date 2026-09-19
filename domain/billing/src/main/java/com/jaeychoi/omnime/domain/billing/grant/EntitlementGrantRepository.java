package com.jaeychoi.omnime.domain.billing.grant;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface EntitlementGrantRepository {

    /** 살아 있는 회원일 때만 남긴다. 없거나 탈퇴한 회원이면 거짓이다. */
    boolean save(EntitlementGrant grant);

    List<EntitlementGrant> findAllByUserId(UUID userId);

    /** 아직 거두지 않은 이 회원의 권한이면 거둔다. 거둔 것이 없으면 거짓이다. */
    boolean revoke(UUID userId, UUID grantId, Instant at);
}
