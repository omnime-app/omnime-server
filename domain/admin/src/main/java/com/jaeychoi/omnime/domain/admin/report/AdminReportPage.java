package com.jaeychoi.omnime.domain.admin.report;

import java.util.List;

/**
 * 신고함 한 페이지.
 *
 * @param pendingCount 처리 대기 신고 수 전체(필터와 무관) — 메뉴의 "처리 대기 N"
 * @param pendingTargets 처리 대기 신고가 있는 대상 수
 */
public record AdminReportPage(
        List<AdminReportSummary> content,
        int page,
        int size,
        long totalElements,
        long pendingCount,
        long pendingTargets) {

    public AdminReportPage {
        content = List.copyOf(content);
    }
}
