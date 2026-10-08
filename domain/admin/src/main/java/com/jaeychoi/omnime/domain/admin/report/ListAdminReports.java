package com.jaeychoi.omnime.domain.admin.report;

import java.time.Clock;
import java.util.Locale;
import java.util.Set;

import com.jaeychoi.omnime.domain.admin.AdminPageRequest;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/** 신고함 목록. 대상이 가려져 있어 감사 로그를 남기지 않는다. */
@RequiredArgsConstructor
public class ListAdminReports {

    private static final Set<String> STATUSES = Set.of("PENDING", "ACTIONED", "DISMISSED");

    private final AdminReportRepository reports;
    private final Clock clock;

    /** @throws PageRequest.InvalidPageRequestException 모르는 상태다(400) */
    public AdminReportPage list(String status, AdminPageRequest page) {
        String normalized =
                status == null || status.isBlank() ? null : status.strip().toUpperCase(Locale.ROOT);
        if (normalized != null && !STATUSES.contains(normalized)) {
            throw new PageRequest.InvalidPageRequestException("status must be one of PENDING, ACTIONED, DISMISSED");
        }
        return reports.list(normalized, clock.instant(), page.toPageRequest());
    }
}
