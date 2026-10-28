package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;

/**
 * 내 신고 한 건. 목록 줄({@link MyReportSummary})과 같은 까닭으로 대상과 처리 결과는 싣지 않는다. 운영자가 남긴 말은 조치에 맞춰 고른 정해진
 * 말이다.
 *
 * @param notes 처리 전에 받은 중간 안내, 오래된 것부터. 없으면 빈 목록
 * @param answer 처리하며 남긴 말. 아직 처리하지 않았거나 남긴 말이 없으면 {@code null}
 */
public record MyReportDetail(
        UUID id,
        ReportTargetType targetType,
        ReportReason reason,
        MyReportStatus status,
        Instant createdAt,
        Instant answeredAt,
        List<ReportNote> notes,
        String answer) {

    public MyReportDetail {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
