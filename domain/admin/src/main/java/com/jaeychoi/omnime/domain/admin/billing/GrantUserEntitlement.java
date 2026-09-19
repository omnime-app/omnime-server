package com.jaeychoi.omnime.domain.admin.billing;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 회원에게 기한을 정해 Plus·광고 제거를 준다. 결제 문의를 풀 때 쓴다. 돈을 받지 않고 유료 기능을 여는 경로라
 * 감사 로그를 남긴다.
 *
 * <p><b>준 뒤에 남긴다.</b> 없는 회원을 짚은 요청까지 기록하면 실제로 준 것과 헛짚음이 같은 무게로 섞인다.
 */
@RequiredArgsConstructor
public class GrantUserEntitlement {

    static final String TARGET_TYPE = "user";

    private final UserEntitlementGrants grants;
    private final RecordAdminAction audit;

    public UUID grant(UUID adminId, UUID userId, String entitlement, Instant endsAt, String reason, String ip) {
        UUID grantId = grants.grant(adminId, userId, entitlement, endsAt, reason)
                .orElseThrow(() -> new AdminUserNotFoundException(userId));
        audit.record(adminId, AdminAuditAction.GRANT_ENTITLEMENT, TARGET_TYPE, userId, ip);
        return grantId;
    }
}
