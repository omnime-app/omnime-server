package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.jaeychoi.omnime.domain.admin.Admin;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AdminStatus;

@Entity
@Table(name = "admins")
class AdminEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AdminRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private AdminStatus status;

    @Column(name = "last_signed_in_at")
    private OffsetDateTime lastSignedInAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected AdminEntity() {}

    static AdminEntity from(Admin admin) {
        AdminEntity entity = new AdminEntity();
        entity.id = admin.id();
        entity.email = admin.email();
        entity.passwordHash = admin.passwordHash();
        entity.role = admin.role();
        entity.status = admin.status();
        entity.lastSignedInAt = toOffsetDateTime(admin.lastSignedInAt());
        entity.createdAt = toOffsetDateTime(admin.createdAt());
        entity.updatedAt = entity.createdAt;
        return entity;
    }

    Admin toDomain() {
        return new Admin(
                id,
                email,
                passwordHash,
                role,
                status,
                lastSignedInAt == null ? null : lastSignedInAt.toInstant(),
                createdAt.toInstant());
    }

    private static OffsetDateTime toOffsetDateTime(java.time.Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
