package com.jaeychoi.omnime.domain.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BootstrapAdminTest {

    private static final Instant NOW = Instant.parse("2026-09-02T12:00:00Z");

    private InMemoryAdminRepository admins;
    private BootstrapAdmin bootstrapAdmin;

    @BeforeEach
    void setUp() {
        admins = new InMemoryAdminRepository();
        bootstrapAdmin = new BootstrapAdmin(admins, new FakeAdminPasswordHasher(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("계정이 하나도 없으면 첫 OWNER를 만든다")
    void createsFirstOwner() {
        assertThat(bootstrapAdmin.bootstrap("owner@omnime.app", "correct horse"))
                .get()
                .satisfies(admin -> {
                    assertThat(admin.role()).isEqualTo(AdminRole.OWNER);
                    assertThat(admin.status()).isEqualTo(AdminStatus.ACTIVE);
                    assertThat(admin.email()).isEqualTo("owner@omnime.app");
                });
    }

    @Test
    @DisplayName("이미 계정이 있으면 아무것도 하지 않는다")
    void doesNothingWhenAdminsExist() {
        bootstrapAdmin.bootstrap("owner@omnime.app", "correct horse");

        // 환경변수를 지우지 않은 채 재기동해도 운영에서 바꾼 비밀번호가 되돌아가지 않아야 한다.
        assertThat(bootstrapAdmin.bootstrap("owner@omnime.app", "another")).isEmpty();
    }

    @Test
    @DisplayName("환경변수가 비어 있으면 만들지 않는다")
    void doesNothingWithoutConfiguration() {
        assertThat(bootstrapAdmin.bootstrap(null, "correct horse")).isEmpty();
        assertThat(bootstrapAdmin.bootstrap("owner@omnime.app", "  ")).isEmpty();
        assertThat(admins.isEmpty()).isTrue();
    }
}
