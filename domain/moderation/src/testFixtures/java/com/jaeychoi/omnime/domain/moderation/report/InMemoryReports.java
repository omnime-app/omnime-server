package com.jaeychoi.omnime.domain.moderation.report;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 신고 표의 메모리 대역. */
public final class InMemoryReports implements Reports {

    private final List<Report> rows = new ArrayList<>();

    @Override
    public synchronized void add(Report report) {
        rows.add(report);
    }

    @Override
    public synchronized Optional<Report> earliestSince(
            UUID reporterId, ReportTargetType type, UUID targetId, Instant since) {
        return rows.stream()
                .filter(row -> row.reporterId().equals(reporterId)
                        && row.targetType() == type
                        && row.targetId().equals(targetId)
                        && row.status() == ReportStatus.PENDING
                        && !row.createdAt().isBefore(since))
                .min(Comparator.comparing(Report::createdAt));
    }

    /** 운영자가 처리한 것처럼 줄의 상태를 바꾼다. */
    public synchronized void resolve(UUID reportId, ReportStatus status) {
        rows.replaceAll(row -> row.id().equals(reportId)
                ? new Report(
                        row.id(),
                        row.reporterId(),
                        row.targetType(),
                        row.targetId(),
                        row.subjectUserId(),
                        row.teamId(),
                        row.reason(),
                        status,
                        row.createdAt())
                : row);
    }

    public synchronized List<Report> all() {
        return List.copyOf(rows);
    }
}
