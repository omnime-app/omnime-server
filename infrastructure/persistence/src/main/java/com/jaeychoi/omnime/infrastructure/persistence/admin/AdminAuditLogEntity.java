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

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.AdminAuditLog;

/** 추가만 한다. 감사 로그를 고치거나 지우는 경로는 코드에 두지 않는다. */
@Entity
@Table(name = "admin_audit_logs")
class AdminAuditLogEntity {

    @Id
    private UUID id;

    @Column(name = "admin_id", nullable = false)
    private UUID adminId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 64)
    private AdminAuditAction action;

    @Column(name = "target_type", length = 32)
    private String targetType;

    @Column(name = "target_id")
    private UUID targetId;

    @Column(length = 45)
    private String ip;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(length = 255)
    private String detail;

    protected AdminAuditLogEntity() {}

    static AdminAuditLogEntity from(AdminAuditLog log) {
        AdminAuditLogEntity entity = new AdminAuditLogEntity();
        entity.id = log.id();
        entity.adminId = log.adminId();
        entity.action = log.action();
        entity.targetType = log.targetType();
        entity.targetId = log.targetId();
        entity.ip = log.ip();
        entity.createdAt = log.createdAt().atOffset(ZoneOffset.UTC);
        entity.detail = log.detail();
        return entity;
    }
}
