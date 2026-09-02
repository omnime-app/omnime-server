package com.jaeychoi.omnime.infrastructure.persistence.admin;

import com.jaeychoi.omnime.domain.admin.AdminAuditLog;
import com.jaeychoi.omnime.domain.admin.AdminAuditLogRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaAdminAuditLogRepository implements AdminAuditLogRepository {

    private final AdminAuditLogJpaRepository logs;

    @Override
    public void append(AdminAuditLog log) {
        logs.save(AdminAuditLogEntity.from(log));
    }
}
