package com.jaeychoi.omnime.domain.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 토큰의 등급을 그대로 믿지 않는다.
 *
 * <p>관리자 토큰 수명이 8시간이라, <b>정지시키거나 강등한 관리자가 최대 8시간 동안 그대로 들어온다.</b>
 * 지표를 보는 것은 감수할 수 있어도 남의 개인정보를 여는 경로에서는 아니다.
 */
class AuthorizeAdminAccessTest {

    private final InMemoryAdmins admins = new InMemoryAdmins();
    private final AuthorizeAdminAccess authorize = new AuthorizeAdminAccess(admins);

    @Test
    void letsAnActiveAdminThrough() {
        Admin viewer = admins.add(AdminRole.VIEWER, AdminStatus.ACTIVE);

        assertThat(authorize.require(viewer.id(), AdminRole.VIEWER).id()).isEqualTo(viewer.id());
    }

    /** 정지는 토큰을 걷지 못한다. 막는 자리는 계정을 다시 읽는 여기뿐이다. */
    @Test
    void stopsASuspendedAdminEvenWithAValidToken() {
        Admin suspended = admins.add(AdminRole.OWNER, AdminStatus.SUSPENDED);

        assertThatThrownBy(() -> authorize.require(suspended.id(), AdminRole.VIEWER))
                .isInstanceOf(AdminAccessDeniedException.class);
    }

    /** 강등도 마찬가지다. 토큰에는 예전 등급이 그대로 실려 있다. */
    @Test
    void judgesOnTheStoredRoleNotTheOneInTheToken() {
        Admin demoted = admins.add(AdminRole.VIEWER, AdminStatus.ACTIVE);

        assertThatThrownBy(() -> authorize.require(demoted.id(), AdminRole.OWNER))
                .isInstanceOf(AdminAccessDeniedException.class);
    }

    /** 위 등급은 아래를 전부 할 수 있다. 그 판단은 AdminRole 하나가 한다. */
    @Test
    void letsAHigherRoleDoWhatALowerOneCan() {
        Admin owner = admins.add(AdminRole.OWNER, AdminStatus.ACTIVE);

        assertThat(authorize.require(owner.id(), AdminRole.VIEWER).role()).isEqualTo(AdminRole.OWNER);
    }

    /** 계정이 지워졌는데 토큰이 살아 있는 경우. 없는 계정을 통과시키면 감사 로그의 주인이 없어진다. */
    @Test
    void stopsATokenWhoseAccountIsGone() {
        assertThatThrownBy(() -> authorize.require(UUID.randomUUID(), AdminRole.VIEWER))
                .isInstanceOf(AdminAccessDeniedException.class);
    }

    private static final class InMemoryAdmins implements AdminRepository {

        private final Map<UUID, Admin> saved = new HashMap<>();

        Admin add(AdminRole role, AdminStatus status) {
            Admin admin = new Admin(UUID.randomUUID(), "a@example.com", "hash", role, status, null, Instant.now());
            saved.put(admin.id(), admin);
            return admin;
        }

        @Override
        public Optional<Admin> findByEmail(String email) {
            return saved.values().stream().filter(a -> a.email().equals(email)).findFirst();
        }

        @Override
        public Optional<Admin> findById(UUID id) {
            return Optional.ofNullable(saved.get(id));
        }

        @Override
        public Admin save(Admin admin) {
            saved.put(admin.id(), admin);
            return admin;
        }

        @Override
        public void touchSignedInAt(UUID adminId, Instant signedInAt) {}

        @Override
        public boolean isEmpty() {
            return saved.isEmpty();
        }
    }
}
