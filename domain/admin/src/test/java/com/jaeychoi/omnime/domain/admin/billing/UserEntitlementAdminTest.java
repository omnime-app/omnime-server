package com.jaeychoi.omnime.domain.admin.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;

/** 돈을 받지 않고 유료 기능을 여는 경로다. 실제로 준·거둔 경우에만, 반드시 누가 했는지가 남는다. */
class UserEntitlementAdminTest {

    private static final Instant NOW = Instant.parse("2026-09-19T00:00:00Z");
    private static final String IP = "203.0.113.7";
    private static final UUID MEMBER = UUID.randomUUID();
    private static final UUID ADMIN = UUID.randomUUID();

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC));
    private final Set<UUID> given = new HashSet<>();
    private final UserEntitlementGrants grants = new UserEntitlementGrants() {
        @Override
        public Optional<UUID> grant(UUID adminId, UUID userId, String entitlement, Instant endsAt, String reason) {
            if (!userId.equals(MEMBER)) {
                return Optional.empty();
            }
            UUID id = UUID.randomUUID();
            given.add(id);
            return Optional.of(id);
        }

        @Override
        public boolean revoke(UUID userId, UUID grantId) {
            return userId.equals(MEMBER) && given.remove(grantId);
        }
    };

    @Test
    void recordsWhoGaveWhatToWhom() {
        UUID grantId = new GrantUserEntitlement(grants, audit)
                .grant(ADMIN, MEMBER, "PLUS", NOW.plusSeconds(86400), "장애 보상", IP);

        assertThat(given).containsExactly(grantId);
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.GRANT_ENTITLEMENT);
            assertThat(log.adminId()).isEqualTo(ADMIN);
            assertThat(log.targetId()).isEqualTo(MEMBER);
            assertThat(log.ip()).isEqualTo(IP);
        });
    }

    @Test
    void recordsNothingForAMemberWhoIsNotThere() {
        assertThatThrownBy(() -> new GrantUserEntitlement(grants, audit)
                        .grant(ADMIN, UUID.randomUUID(), "PLUS", NOW.plusSeconds(86400), "보상", IP))
                .isInstanceOf(AdminUserNotFoundException.class);
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void revokesOnceAndRecordsIt() {
        UUID grantId = new GrantUserEntitlement(grants, audit)
                .grant(ADMIN, MEMBER, "AD_FREE", NOW.plusSeconds(86400), "보상", IP);
        RevokeUserEntitlement revoke = new RevokeUserEntitlement(grants, audit);

        revoke.revoke(ADMIN, MEMBER, grantId, IP);

        assertThat(logs.appended())
                .extracting(log -> log.action())
                .containsExactly(AdminAuditAction.GRANT_ENTITLEMENT, AdminAuditAction.REVOKE_ENTITLEMENT);
        assertThatThrownBy(() -> revoke.revoke(ADMIN, MEMBER, grantId, IP))
                .isInstanceOf(AdminEntitlementGrantNotFoundException.class);
        assertThat(logs.appended()).hasSize(2);
    }
}
