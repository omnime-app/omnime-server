package com.jaeychoi.omnime.domain.admin.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/** 운영 채널 짝은 그 사람의 버튼이 누구 이름으로 실행되는지를 정한다. 맺고 푼 것마다 누가 했는지가 남는다. */
class OpsOperatorAdminTest {

    private static final Instant NOW = Instant.parse("2026-10-29T09:00:00Z");
    private static final UUID ACTOR = UUID.randomUUID();
    private static final String IP = "203.0.113.7";
    private static final String REF = "123456789012345678";

    private final InMemoryAdminRepository admins = new InMemoryAdminRepository();
    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC));
    private final Map<UUID, String> pairs = new HashMap<>();
    private final OpsOperatorLinks links = new OpsOperatorLinks() {
        @Override
        public List<OpsOperatorLink> list() {
            return List.of();
        }

        @Override
        public Optional<OpsOperatorLink> find(UUID adminId) {
            return admins.findById(adminId)
                    .map(admin ->
                            new OpsOperatorLink(admin.id(), admin.email(), admin.role(), pairs.get(adminId), NOW));
        }

        @Override
        public boolean link(UUID adminId, String channelUserRef, Instant at) {
            boolean taken = pairs.entrySet().stream()
                    .anyMatch(pair -> pair.getValue().equals(channelUserRef)
                            && !pair.getKey().equals(adminId));
            if (taken) {
                return false;
            }
            pairs.put(adminId, channelUserRef);
            return true;
        }

        @Override
        public Optional<String> unlink(UUID adminId) {
            return Optional.ofNullable(pairs.remove(adminId));
        }
    };
    private final LinkOpsOperator link = new LinkOpsOperator(admins, links, audit, Clock.fixed(NOW, ZoneOffset.UTC));
    private final UnlinkOpsOperator unlink = new UnlinkOpsOperator(links, audit);

    @Test
    void linksAnActiveOperatorAndRecordsWhoLinkedWhichChannelUser() {
        UUID operator = admin(AdminRole.OPERATOR, AdminStatus.ACTIVE);

        OpsOperatorLink linked = link.link(ACTOR, operator, " " + REF + " ", IP);

        assertThat(linked.channelUserRef()).isEqualTo(REF);
        assertThat(logs.appended())
                .extracting(
                        AdminAuditLog::action, AdminAuditLog::adminId, AdminAuditLog::targetId, AdminAuditLog::detail)
                .containsExactly(tuple(AdminAuditAction.LINK_OPS_OPERATOR, ACTOR, operator, "channelUserRef=" + REF));
    }

    @Test
    void refusesAnythingButSeventeenToTwentyDigitsBeforeTouchingTheLinks() {
        UUID operator = admin(AdminRole.OWNER, AdminStatus.ACTIVE);

        for (String bad :
                new String[] {"1234567890123456", "123456789012345678901", "@jaey", "12345678901234567a", "", null}) {
            assertThatThrownBy(() -> link.link(ACTOR, operator, bad, IP))
                    .isInstanceOf(InvalidOpsOperatorException.class)
                    .extracting(e -> ((InvalidOpsOperatorException) e).reason())
                    .isEqualTo(InvalidOpsOperatorException.Reason.CHANNEL_USER_REF);
        }
        assertThat(pairs).isEmpty();
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void refusesViewersSuspendedAdminsAndAccountsThatAreNotThere() {
        UUID viewer = admin(AdminRole.VIEWER, AdminStatus.ACTIVE);
        UUID suspended = admin(AdminRole.OPERATOR, AdminStatus.SUSPENDED);

        assertThatThrownBy(() -> link.link(ACTOR, viewer, REF, IP))
                .isInstanceOf(InvalidOpsOperatorException.class)
                .extracting(e -> ((InvalidOpsOperatorException) e).reason())
                .isEqualTo(InvalidOpsOperatorException.Reason.NOT_ELIGIBLE);
        assertThatThrownBy(() -> link.link(ACTOR, suspended, REF, IP)).isInstanceOf(InvalidOpsOperatorException.class);
        assertThatThrownBy(() -> link.link(ACTOR, UUID.randomUUID(), REF, IP))
                .isInstanceOf(OpsAdminNotFoundException.class);
        assertThat(pairs).isEmpty();
    }

    @Test
    void aChannelUserLinkedToAnotherAdminConflictsAndLeavesNoAuditTrail() {
        UUID first = admin(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        UUID second = admin(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        link.link(ACTOR, first, REF, IP);

        assertThatThrownBy(() -> link.link(ACTOR, second, REF, IP)).isInstanceOf(OpsChannelUserTakenException.class);

        assertThat(pairs).containsExactly(Map.entry(first, REF));
        assertThat(logs.appended()).hasSize(1);
    }

    @Test
    void unlinkingRecordsTheRemovedChannelUserAndUnlinkingNothingIsNotFound() {
        UUID operator = admin(AdminRole.OPERATOR, AdminStatus.ACTIVE);
        link.link(ACTOR, operator, REF, IP);

        unlink.unlink(ACTOR, operator, IP);

        assertThat(pairs).isEmpty();
        assertThat(logs.appended().get(1).action()).isEqualTo(AdminAuditAction.UNLINK_OPS_OPERATOR);
        assertThat(logs.appended().get(1).detail()).isEqualTo("channelUserRef=" + REF);
        assertThatThrownBy(() -> unlink.unlink(ACTOR, operator, IP)).isInstanceOf(OpsOperatorNotLinkedException.class);
        assertThat(logs.appended()).hasSize(2);
    }

    private UUID admin(AdminRole role, AdminStatus status) {
        UUID id = UUID.randomUUID();
        admins.save(new Admin(id, id + "@omnime.test", "x", role, status, null, NOW));
        return id;
    }
}
