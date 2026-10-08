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
                        && !row.createdAt().isBefore(since))
                .min(Comparator.comparing(Report::createdAt));
    }

    public synchronized List<Report> all() {
        return List.copyOf(rows);
    }
}
