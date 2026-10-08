package com.jaeychoi.omnime.domain.admin.suspension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;
import com.jaeychoi.omnime.domain.admin.directory.AdminUserNotFoundException;

/** 정지는 사용자의 모든 요청을 막는 일이다. 건 사람과 푼 사람이 남아야 한다. */
class SuspendUserTest {

    private static final Instant NOW = Instant.parse("2026-10-08T00:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID MEMBER = UUID.randomUUID();
    private static final String IP = "203.0.113.7";

    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final Map<UUID, AdminUserSuspension> rows = new HashMap<>();
    private final AdminUserSuspensions suspensions = new AdminUserSuspensions() {
        @Override
        public boolean suspend(UUID userId, Instant at, Instant until, String reason) {
            if (!userId.equals(MEMBER)) {
                return false;
            }
            rows.put(userId, new AdminUserSuspension(at, until, reason, true));
            return true;
        }

        @Override
        public boolean lift(UUID userId) {
            return rows.remove(userId) != null;
        }

        @Override
        public Optional<AdminUserSuspension> of(UUID userId) {
            return Optional.ofNullable(rows.get(userId));
        }
    };
    private final SuspendUser suspendUser = new SuspendUser(suspensions, new RecordAdminAction(logs, clock), clock);

    @Test
    void suspendsAndRecordsTheEnd() {
        Instant until = NOW.plusSeconds(86400 * 7);

        AdminUserSuspension suspension = suspendUser.suspend(ADMIN, MEMBER, until, " 욕설 반복 ", IP);

        assertThat(suspension.suspendedUntil()).isEqualTo(until);
        assertThat(suspension.reason()).isEqualTo("욕설 반복");
        assertThat(logs.appended()).singleElement().satisfies(log -> {
            assertThat(log.action()).isEqualTo(AdminAuditAction.SUSPEND_USER);
            assertThat(log.targetId()).isEqualTo(MEMBER);
            assertThat(log.detail()).isEqualTo("until=" + until);
        });
    }

    @Test
    void anIndefiniteSuspensionIsRecordedAsSuch() {
        suspendUser.suspend(ADMIN, MEMBER, null, "사칭", IP);

        assertThat(logs.appended())
                .singleElement()
                .extracting(log -> log.detail())
                .isEqualTo("until=indefinite");
    }

    @Test
    void rejectsAMissingReasonAPastEndAndAnUnknownUser() {
        assertThatThrownBy(() -> suspendUser.suspend(ADMIN, MEMBER, null, " ", IP))
                .isInstanceOf(InvalidSuspensionException.class);
        assertThatThrownBy(() -> suspendUser.suspend(ADMIN, MEMBER, NOW, "스팸", IP))
                .isInstanceOf(InvalidSuspensionException.class);
        assertThatThrownBy(() -> suspendUser.suspend(ADMIN, UUID.randomUUID(), null, "스팸", IP))
                .isInstanceOf(AdminUserNotFoundException.class);
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void liftingIsIdempotentAndRecordedOnlyWhenSomethingWasLifted() {
        suspendUser.suspend(ADMIN, MEMBER, null, "스팸", IP);

        suspendUser.lift(ADMIN, MEMBER, IP);
        suspendUser.lift(ADMIN, MEMBER, IP);

        assertThat(logs.appended())
                .extracting(log -> log.action())
                .containsExactly(AdminAuditAction.SUSPEND_USER, AdminAuditAction.UNSUSPEND_USER);
        assertThat(suspendUser.current(MEMBER)).isEmpty();
    }
}
