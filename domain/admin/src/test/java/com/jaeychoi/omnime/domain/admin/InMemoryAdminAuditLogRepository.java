package com.jaeychoi.omnime.domain.admin;

import java.util.ArrayList;
import java.util.List;

class InMemoryAdminAuditLogRepository implements AdminAuditLogRepository {

    private final List<AdminAuditLog> appended = new ArrayList<>();

    @Override
    public void append(AdminAuditLog log) {
        appended.add(log);
    }

    List<AdminAuditLog> appended() {
        return List.copyOf(appended);
    }
}
