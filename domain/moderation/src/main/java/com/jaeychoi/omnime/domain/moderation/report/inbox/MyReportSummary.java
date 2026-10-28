package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.moderation.report.ReportReason;
import com.jaeychoi.omnime.domain.moderation.report.ReportTargetType;

/**
 * 내 신고 목록의 한 줄. <b>무엇을 신고했는지는 종류만 싣는다</b> — 대상 id·이름, 책임자, 모임, 처리한 조치와 운영자는 읽지도 않는다. 대상의
 * 이름은 바뀌거나 숨겨질 수 있고, 처리 결과는 신고한 사람에게 알리지 않는 것이다.
 *
 * @param answeredAt 처리한 때. 아직이면 {@code null}
 * @param unread 처리했거나 중간 안내가 온 것을 마지막으로 연 뒤에 아직 보지 않았다
 */
public record MyReportSummary(
        UUID id,
        ReportTargetType targetType,
        ReportReason reason,
        MyReportStatus status,
        Instant createdAt,
        Instant answeredAt,
        boolean unread) {}
