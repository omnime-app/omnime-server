package com.jaeychoi.omnime.domain.admin.report;

import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.AdminAuditAction;
import com.jaeychoi.omnime.domain.admin.RecordAdminAction;

import lombok.RequiredArgsConstructor;

/** 신고 상세(가림)와 원문 보기. 원문은 사용자가 쓴 글을 연 순간이라 감사 로그 {@code VIEW_REPORT_ORIGINAL}을 남긴다. */
@RequiredArgsConstructor
public class GetAdminReport {

    static final String TARGET_TYPE = "report";

    private final AdminReportRepository reports;
    private final RecordAdminAction audit;

    /** @throws AdminReportNotFoundException 없는 신고다(404) */
    public AdminReportDetail detail(UUID reportId) {
        return reports.detail(reportId).orElseThrow(() -> new AdminReportNotFoundException(reportId));
    }

    /** @throws AdminReportNotFoundException 없는 신고다(404) */
    public AdminReportOriginal original(UUID adminId, UUID reportId, String ip) {
        AdminReportOriginal original =
                reports.original(reportId).orElseThrow(() -> new AdminReportNotFoundException(reportId));
        audit.record(adminId, AdminAuditAction.VIEW_REPORT_ORIGINAL, TARGET_TYPE, reportId, ip);
        return original;
    }
}
