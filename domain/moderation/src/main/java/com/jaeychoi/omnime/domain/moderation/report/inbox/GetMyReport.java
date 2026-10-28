package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 내 신고 한 건을 연다. 열면 그때까지 온 중간 안내와 처리 결과를 읽은 것이다. 읽은 때는 읽기 전에 잡는다 — 읽는 사이에 들어온 안내가 보이지
 * 않은 채 읽은 것으로 묻히지 않게(문의함과 같다).
 */
@RequiredArgsConstructor
public class GetMyReport {

    private final ReportInbox inbox;
    private final Clock clock;

    public MyReportDetail open(UUID reporterId, UUID reportId) {
        Instant openedAt = clock.instant();
        MyReportDetail report =
                inbox.findOwn(reporterId, reportId).orElseThrow(() -> new ReportNotFoundException(reportId));
        inbox.markSeen(reporterId, reportId, openedAt);
        return report;
    }
}
