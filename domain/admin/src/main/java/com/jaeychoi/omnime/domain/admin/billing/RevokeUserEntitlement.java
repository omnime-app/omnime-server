package com.jaeychoi.omnime.domain.admin.billing;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/** 관리자가 준 권한을 거둔다. 거둔 뒤에만 남긴다. */
@RequiredArgsConstructor
public class RevokeUserEntitlement {

    private final UserEntitlementGrants grants;
    private final RecordAdminAction audit;

    public void revoke(UUID adminId, UUID userId, UUID grantId, String ip) {
        if (!grants.revoke(userId, grantId)) {
            throw new AdminEntitlementGrantNotFoundException(grantId);
        }
        audit.record(adminId, AdminAuditAction.REVOKE_ENTITLEMENT, GrantUserEntitlement.TARGET_TYPE, userId, ip);
    }
}
