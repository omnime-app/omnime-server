package com.jaeychoi.omnime.infrastructure.persistence.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 관리자 계정과 감사 로그의 <b>DB가 소유한 두 약속</b>을 실제 Postgres에 걸어 고정한다.
 *
 * <p>둘 다 애플리케이션 검사만으로는 서지 않는다. 이메일 유일성은 동시에 들어온 두 요청을 모두
 * 통과시킬 수 있고, "감사 로그는 지워지지 않는다"는 코드에 지우는 경로를 두지 않는 것만으로는
 * 보장되지 않는다 — 관리자를 지우면 함께 사라지도록 스키마를 짰다면 그것으로 끝이다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AdminBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-09-02T12:00:00Z");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private AdminJpaRepository admins;

    @Autowired
    private AdminAuditLogJpaRepository auditLogs;

    @Autowired
    private EntityManager entityManager;

    private UUID persistAdmin(String email) {
        Admin admin = Admin.create(email, "$2a$10$notarealhash", AdminRole.OWNER, NOW);
        admins.saveAndFlush(AdminEntity.from(admin));
        return admin.id();
    }

    @Test
    @DisplayName("대소문자만 다른 이메일은 같은 계정으로 보고 두 번째를 거절한다")
    void foldsEmailCaseInTheUniqueIndex() {
        persistAdmin("owner@omnime.app");

        // 애플리케이션이 이미 소문자로 접지만, 그 경로를 거치지 않고 들어온 값을 막는 자리는 DB다.
        // Admin.create()는 이메일을 접으므로 접히지 않은 값을 넣으려면 생성자를 직접 쓴다.
        AdminEntity duplicate = AdminEntity.from(new Admin(
                UUID.randomUUID(), "OWNER@omnime.app", "$2a$10$x", AdminRole.VIEWER, AdminStatus.ACTIVE, null, NOW));

        assertThatThrownBy(() -> admins.saveAndFlush(duplicate)).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("감사 로그가 남은 관리자는 지워지지 않는다")
    void keepsTheAuditTrailWhenAnAdminIsDeleted() {
        UUID adminId = persistAdmin("operator@omnime.app");
        auditLogs.saveAndFlush(AdminAuditLogEntity.from(
                AdminAuditLog.of(adminId, AdminAuditAction.VIEW_USER, "user", UUID.randomUUID(), "203.0.113.7", NOW)));
        entityManager.clear();

        // CASCADE를 걸지 않은 것이 이 결과다. 관리자를 지워서 그가 한 일을 지울 수 있으면 감사 로그가 아니다.
        assertThatThrownBy(() -> {
                    admins.deleteById(adminId);
                    admins.flush();
                })
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("대상이 없는 행동도 그대로 남는다")
    void storesActionsWithoutATarget() {
        UUID adminId = persistAdmin("viewer@omnime.app");

        auditLogs.saveAndFlush(
                AdminAuditLogEntity.from(AdminAuditLog.of(adminId, AdminAuditAction.SIGN_IN, null, null, null, NOW)));

        assertThat(auditLogs.count()).isEqualTo(1);
    }
}
