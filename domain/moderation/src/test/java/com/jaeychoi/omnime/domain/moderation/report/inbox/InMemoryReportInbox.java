package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/** 내 신고 대역. 페이지는 넘기지 않고 받은 한도만 적어 둔다 — 커서·정렬·읽지 않음 규칙은 저장소 시험이 실제 Postgres로 본다. */
final class InMemoryReportInbox implements ReportInbox {

    private final Map<UUID, UUID> reporters = new LinkedHashMap<>();
    private final Map<UUID, MyReportDetail> reports = new LinkedHashMap<>();
    private final Map<UUID, Instant> seen = new LinkedHashMap<>();
    private final List<Integer> requestedLimits = new ArrayList<>();

    void store(UUID reporter, MyReportDetail report) {
        reporters.put(report.id(), reporter);
        reports.put(report.id(), report);
    }

    List<Integer> requestedLimits() {
        return requestedLimits;
    }

    Optional<Instant> seenAt(UUID reportId) {
        return Optional.ofNullable(seen.get(reportId));
    }

    @Override
    public CursorPage<MyReportSummary> findPage(UUID reporterId, String cursor, int limit) {
        requestedLimits.add(limit);
        return new CursorPage<>(List.of(), null, false);
    }

    @Override
    public Optional<MyReportDetail> findOwn(UUID reporterId, UUID reportId) {
        return reporterId.equals(reporters.get(reportId)) ? Optional.of(reports.get(reportId)) : Optional.empty();
    }

    @Override
    public void markSeen(UUID reporterId, UUID reportId, Instant seenAt) {
        if (reporterId.equals(reporters.get(reportId))) {
            seen.merge(reportId, seenAt, (before, now) -> now.isAfter(before) ? now : before);
        }
    }

    @Override
    public long countUnread(UUID reporterId) {
        return reports.values().stream()
                .filter(report -> reporterId.equals(reporters.get(report.id())))
                .filter(report -> report.answeredAt() != null && !seen.containsKey(report.id()))
                .count();
    }
}
