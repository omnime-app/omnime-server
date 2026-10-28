package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 마지막으로 연 뒤에 처리되었거나 중간 안내가 온 내 신고 수 — 문의·신고함에 점을 켤지. */
@RequiredArgsConstructor
public class CountUnreadReports {

    private final ReportInbox inbox;

    public long count(UUID reporterId) {
        return inbox.countUnread(reporterId);
    }
}
