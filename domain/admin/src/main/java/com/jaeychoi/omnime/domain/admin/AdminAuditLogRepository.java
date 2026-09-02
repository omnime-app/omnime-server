package com.jaeychoi.omnime.domain.admin;

public interface AdminAuditLogRepository {

    void append(AdminAuditLog log);
}
