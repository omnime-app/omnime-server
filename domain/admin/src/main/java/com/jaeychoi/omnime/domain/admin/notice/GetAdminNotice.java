package com.jaeychoi.omnime.domain.admin.notice;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/** 공지 한 건. 아직 발행되지 않은 것도 보인다 — 예약해 둔 글을 고치려면 먼저 열어야 한다. */
@RequiredArgsConstructor
public class GetAdminNotice {

    private final AdminNoticeRepository notices;

    public AdminNoticeDetail byId(UUID noticeId) {
        return notices.findDetail(noticeId).orElseThrow(() -> new AdminNoticeNotFoundException(noticeId));
    }
}
