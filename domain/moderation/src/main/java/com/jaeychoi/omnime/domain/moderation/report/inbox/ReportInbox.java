package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 신고한 사람이 자기 신고와 운영자의 말을 보는 자리(문의·신고함). 모든 조회는 <b>신고한 그 사람의 것만</b> 본다 — 남의 신고는 없는 것과 같다.
 *
 * <p>신고 하나의 중간 안내는 같은 대상의 신고 건에 남은 안내 가운데 이 신고를 접수한 뒤부터 처리할 때까지 온 것이다. 안내 알림이 간 사람과
 * 같다(그때 처리를 기다리던 신고자).
 *
 * <p><b>읽지 않음</b>은 운영자가 마지막으로 말한 때(처리한 때 또는 마지막 중간 안내)가 마지막으로 연 때보다 뒤인 것이다.
 */
public interface ReportInbox {

    /** 새것부터. 커서는 {@code (created_at, id)}이고 읽을 수 없는 커서는 첫 페이지로 본다. {@code limit}은 호출자가 상한을 씌운 값이다. */
    CursorPage<MyReportSummary> findPage(UUID reporterId, String cursor, int limit);

    /** 내 신고가 아니면 비어 있다 — 없는 것과 구분하지 않는다. */
    Optional<MyReportDetail> findOwn(UUID reporterId, UUID reportId);

    /** 내 신고를 연 때를 적는다. 늦게 도착한 쓰기가 더 이른 때로 되돌리지 않는다. */
    void markSeen(UUID reporterId, UUID reportId, Instant seenAt);

    /** 마지막으로 연 뒤에 처리되었거나 중간 안내가 온 내 신고 수. */
    long countUnread(UUID reporterId);
}
