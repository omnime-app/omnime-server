package com.jaeychoi.omnime.domain.admin.billing;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 그 회원에게 거둘 수 있는 그런 권한이 없다 — 없는 ID이거나, 다른 회원의 것이거나, 이미 거뒀다. */
public class AdminEntitlementGrantNotFoundException extends DomainException {

    public AdminEntitlementGrantNotFoundException(UUID grantId) {
        super("entitlement grant not found: " + grantId);
    }
}
