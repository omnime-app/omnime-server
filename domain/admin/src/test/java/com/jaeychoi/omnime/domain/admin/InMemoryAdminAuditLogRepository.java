package com.jaeychoi.omnime.domain.admin;

import java.util.ArrayList;
import java.util.List;

/** 감사 로그를 남기는 유스케이스가 여러 패키지에 있어 공개해 둔다. 시험 전용이다. */
public class InMemoryAdminAuditLogRepository implements AdminAuditLogRepository {

    private final List<AdminAuditLog> appended = new ArrayList<>();

    @Override
    public void append(AdminAuditLog log) {
        appended.add(log);
    }

    public List<AdminAuditLog> appended() {
        return List.copyOf(appended);
    }
}
