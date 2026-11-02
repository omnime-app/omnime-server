package com.jaeychoi.omnime.domain.admin.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAccessDeniedException;
import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.AdminPasswordHasher;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.domain.admin.InMemoryAdminAuditLogRepository;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

/** 관리자 계정 바꾸기는 OWNER만, 자기 자신은 못 바꾸고, 정지되지 않은 OWNER가 늘 하나는 남는다. 바꾼 것마다 누가 했는지가 남는다. */
class AdminAccountManagementTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");
    private static final String IP = "203.0.113.7";
    private static final String PASSWORD = "correct-horse-battery";

    private final InMemoryAccounts accounts = new InMemoryAccounts();
    private final InMemoryAdminAuditLogRepository logs = new InMemoryAdminAuditLogRepository();
    private final RecordAdminAction audit = new RecordAdminAction(logs, Clock.fixed(NOW, ZoneOffset.UTC));
    private final AdminPasswordHasher passwords = new AdminPasswordHasher() {
        @Override
        public String hash(String rawPassword) {
            return "hashed:" + rawPassword;
        }

        @Override
        public boolean matches(String rawPassword, String passwordHash) {
            return hash(rawPassword).equals(passwordHash);
        }

        @Override
        public boolean matchesNoAccount(String rawPassword) {
            return false;
        }
    };
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final CreateAdminAccount create = new CreateAdminAccount(accounts, passwords, audit, clock);
    private final ChangeAdminRole changeRole = new ChangeAdminRole(accounts, audit, clock);
    private final ChangeAdminStatus changeStatus = new ChangeAdminStatus(accounts, audit, clock);

    @Test
    void anOwnerCreatesAnAccountWithAHashedPasswordAndAnAuditLineWithoutTheEmail() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        AdminAccount created = create.create(owner, " New@Omnime.TEST ", PASSWORD, AdminRole.VIEWER, IP);

        assertThat(created.email()).isEqualTo("new@omnime.test");
        assertThat(created.role()).isEqualTo(AdminRole.VIEWER);
        assertThat(created.status()).isEqualTo(AdminStatus.ACTIVE);
        assertThat(accounts.hashOf(created.id())).isEqualTo("hashed:" + PASSWORD);
        assertThat(logs.appended())
                .extracting(
                        AdminAuditLog::adminId, AdminAuditLog::action, AdminAuditLog::targetId, AdminAuditLog::detail)
                .containsExactly(tuple(owner, AdminAuditAction.MANAGE_ADMIN, created.id(), "create role=VIEWER"));
        assertThat(logs.appended().get(0).detail()).doesNotContain("new@").doesNotContain(PASSWORD);
        assertThat(accounts.locks).isEqualTo(1);
    }

    @Test
    void creatingRefusesShortOrOverlongPasswordsAndTakenEmails() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        assertThatThrownBy(() -> create.create(owner, "a@omnime.test", "short-pass1", AdminRole.VIEWER, IP))
                .isInstanceOf(AdminAccountRefusedException.class)
                .extracting("reason")
                .isEqualTo(AdminAccountRefusedException.Reason.PASSWORD);
        // 한글 25자는 75바이트 — 글자 수로는 짧아도 bcrypt가 뒤를 버리는 길이다.
        assertThatThrownBy(() -> create.create(owner, "a@omnime.test", "가".repeat(25), AdminRole.VIEWER, IP))
                .isInstanceOf(AdminAccountRefusedException.class);
        assertThat(create.create(owner, "a@omnime.test", "가".repeat(24), AdminRole.VIEWER, IP))
                .isNotNull();
        assertThatThrownBy(() -> create.create(owner, "A@omnime.test", PASSWORD, AdminRole.OWNER, IP))
                .isInstanceOf(AdminEmailTakenException.class);
        assertThat(logs.appended()).hasSize(1);
    }

    @Test
    void anOwnerChangesAnotherAdminsRoleAndTheSameRoleIsANoOp() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        UUID viewer = accounts.add(AdminRole.VIEWER, AdminStatus.ACTIVE);

        assertThat(changeRole.change(owner, viewer, AdminRole.OPERATOR, IP).role())
                .isEqualTo(AdminRole.OPERATOR);
        assertThat(changeRole.change(owner, viewer, AdminRole.OPERATOR, IP).role())
                .isEqualTo(AdminRole.OPERATOR);

        assertThat(logs.appended())
                .extracting(AdminAuditLog::targetId, AdminAuditLog::detail)
                .containsExactly(tuple(viewer, "role=VIEWER->OPERATOR"));
    }

    @Test
    void nobodyChangesTheirOwnRoleOrSuspendsThemselves() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        assertThatThrownBy(() -> changeRole.change(owner, owner, AdminRole.VIEWER, IP))
                .isInstanceOf(AdminAccountRefusedException.class)
                .extracting("reason")
                .isEqualTo(AdminAccountRefusedException.Reason.SELF);
        assertThatThrownBy(() -> changeStatus.change(owner, owner, AdminStatus.SUSPENDED, IP))
                .isInstanceOf(AdminAccountRefusedException.class)
                .extracting("reason")
                .isEqualTo(AdminAccountRefusedException.Reason.SELF);
        assertThat(accounts.find(owner).orElseThrow().isActiveOwner()).isTrue();
        assertThat(logs.appended()).isEmpty();
    }

    @Test
    void anActorWhoLostOwnerWhileWaitingForTheLockIsRefused() {
        UUID first = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        UUID second = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        changeRole.change(first, second, AdminRole.OPERATOR, IP);

        // 둘째는 등급 검사를 OWNER로 통과했지만 잠금을 얻었을 때는 이미 OPERATOR다.
        assertThatThrownBy(() -> changeRole.change(second, first, AdminRole.OPERATOR, IP))
                .isInstanceOf(AdminAccessDeniedException.class);
        assertThatThrownBy(() -> changeStatus.change(second, first, AdminStatus.SUSPENDED, IP))
                .isInstanceOf(AdminAccessDeniedException.class);
        assertThatThrownBy(() -> create.create(second, "x@omnime.test", PASSWORD, AdminRole.OWNER, IP))
                .isInstanceOf(AdminAccessDeniedException.class);
        assertThat(accounts.countActiveOwners()).isEqualTo(1);
    }

    @Test
    void theLastActiveOwnerCannotBeDemotedOrSuspended() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        UUID other = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        // 저장소가 셈을 틀리게 돌려주는 경우 — 하는 사람·자기 자신 검사가 언젠가 풀려도 마지막 칸이 막는지 본다.
        accounts.ownerCountOverride = 1;

        assertThatThrownBy(() -> changeRole.change(owner, other, AdminRole.VIEWER, IP))
                .isInstanceOf(AdminAccountRefusedException.class)
                .extracting("reason")
                .isEqualTo(AdminAccountRefusedException.Reason.LAST_OWNER);
        assertThatThrownBy(() -> changeStatus.change(owner, other, AdminStatus.SUSPENDED, IP))
                .isInstanceOf(AdminAccountRefusedException.class)
                .extracting("reason")
                .isEqualTo(AdminAccountRefusedException.Reason.LAST_OWNER);
        assertThat(accounts.find(other).orElseThrow().isActiveOwner()).isTrue();
    }

    @Test
    void suspendingAndUnsuspendingLeaveTheRoleAndAuditBothWays() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);
        UUID operator = accounts.add(AdminRole.OPERATOR, AdminStatus.ACTIVE);

        assertThat(changeStatus
                        .change(owner, operator, AdminStatus.SUSPENDED, IP)
                        .status())
                .isEqualTo(AdminStatus.SUSPENDED);
        assertThat(changeStatus
                        .change(owner, operator, AdminStatus.SUSPENDED, IP)
                        .status())
                .isEqualTo(AdminStatus.SUSPENDED);
        AdminAccount back = changeStatus.change(owner, operator, AdminStatus.ACTIVE, IP);

        assertThat(back.role()).isEqualTo(AdminRole.OPERATOR);
        assertThat(back.status()).isEqualTo(AdminStatus.ACTIVE);
        assertThat(logs.appended())
                .extracting(AdminAuditLog::detail)
                .containsExactly("status=ACTIVE->SUSPENDED", "status=SUSPENDED->ACTIVE");
    }

    @Test
    void anUnknownTargetIsNotFound() {
        UUID owner = accounts.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        assertThatThrownBy(() -> changeRole.change(owner, UUID.randomUUID(), AdminRole.VIEWER, IP))
                .isInstanceOf(AdminAccountNotFoundException.class);
    }

    /** 해시를 따로 들고, 읽기는 해시 없는 줄만 낸다 — 어댑터와 같은 모양이다. */
    private static final class InMemoryAccounts implements AdminAccounts {

        private final Map<UUID, AdminAccount> rows = new LinkedHashMap<>();
        private final Map<UUID, String> hashes = new LinkedHashMap<>();
        private int locks;
        private Integer ownerCountOverride;

        UUID add(AdminRole role, AdminStatus status) {
            UUID id = UUID.randomUUID();
            rows.put(id, new AdminAccount(id, id + "@omnime.test", role, status, null, NOW));
            return id;
        }

        String hashOf(UUID id) {
            return hashes.get(id);
        }

        @Override
        public void lock() {
            locks++;
        }

        @Override
        public List<AdminAccount> list() {
            List<AdminAccount> all = new ArrayList<>(rows.values());
            all.sort(Comparator.comparing(AdminAccount::email));
            return all;
        }

        @Override
        public Optional<AdminAccount> find(UUID id) {
            return Optional.ofNullable(rows.get(id));
        }

        @Override
        public int countActiveOwners() {
            if (ownerCountOverride != null) {
                return ownerCountOverride;
            }
            return (int)
                    rows.values().stream().filter(AdminAccount::isActiveOwner).count();
        }

        @Override
        public boolean insert(Admin admin) {
            if (rows.values().stream().anyMatch(row -> row.email().equalsIgnoreCase(admin.email()))) {
                return false;
            }
            rows.put(
                    admin.id(),
                    new AdminAccount(admin.id(), admin.email(), admin.role(), admin.status(), null, admin.createdAt()));
            hashes.put(admin.id(), admin.passwordHash());
            return true;
        }

        @Override
        public void changeRole(UUID id, AdminRole role, Instant at) {
            AdminAccount row = rows.get(id);
            rows.put(id, new AdminAccount(id, row.email(), role, row.status(), row.lastSignedInAt(), row.createdAt()));
        }

        @Override
        public void changeStatus(UUID id, AdminStatus status, Instant at) {
            AdminAccount row = rows.get(id);
            rows.put(id, new AdminAccount(id, row.email(), row.role(), status, row.lastSignedInAt(), row.createdAt()));
        }
    }
}
