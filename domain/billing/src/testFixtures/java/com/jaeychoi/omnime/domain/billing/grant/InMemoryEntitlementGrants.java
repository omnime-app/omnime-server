package com.jaeychoi.omnime.domain.billing.grant;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 관리자가 준 권한의 인메모리 대역. 살아 있는 회원 목록을 따로 들어 "없는 회원이면 쓰지 않는다"를 흉내 낸다. */
public class InMemoryEntitlementGrants implements EntitlementGrantRepository {

    private final List<EntitlementGrant> grants = new ArrayList<>();
    private final Set<UUID> missingUsers = new HashSet<>();

    public void markMissing(UUID userId) {
        missingUsers.add(userId);
    }

    @Override
    public boolean save(EntitlementGrant grant) {
        if (missingUsers.contains(grant.userId())) {
            return false;
        }
        grants.add(grant);
        return true;
    }

    @Override
    public List<EntitlementGrant> findAllByUserId(UUID userId) {
        return grants.stream().filter(grant -> grant.userId().equals(userId)).toList();
    }

    @Override
    public boolean revoke(UUID userId, UUID grantId, Instant at) {
        for (int i = 0; i < grants.size(); i++) {
            EntitlementGrant grant = grants.get(i);
            if (grant.id().equals(grantId) && grant.userId().equals(userId) && grant.revokedAt() == null) {
                grants.set(
                        i,
                        new EntitlementGrant(
                                grant.id(),
                                grant.userId(),
                                grant.entitlement(),
                                grant.startsAt(),
                                grant.endsAt(),
                                grant.reason(),
                                grant.grantedBy(),
                                at));
                return true;
            }
        }
        return false;
    }
}
