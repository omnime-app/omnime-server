package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

/** 처리할 신고 하나 — 무엇에 대한 것이고 누구·어느 모임에 조치하는가. */
public record ReportRef(
        UUID id, String status, String targetType, UUID targetId, UUID subjectUserId, UUID teamId, String reason) {

    public boolean pending() {
        return "PENDING".equals(status);
    }
}
