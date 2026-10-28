package com.jaeychoi.omnime.domain.moderation.report.inbox;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/** 내 신고 목록, 새것부터. 한 페이지의 상한은 문의함과 같다 — 앱의 문의·신고함이 두 목록을 같은 모양으로 넘긴다. */
@RequiredArgsConstructor
public class ListMyReports {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 50;

    private final ReportInbox inbox;

    public CursorPage<MyReportSummary> list(UUID reporterId, String cursor, Integer limit) {
        return inbox.findPage(reporterId, cursor, pageSize(limit));
    }

    /** 0 이하는 틀린 요청이라 400이다. 상한을 넘는 것은 상한까지 준다. */
    private static int pageSize(Integer requested) {
        if (requested == null) {
            return DEFAULT_PAGE_SIZE;
        }
        if (requested < 1) {
            throw new PageRequest.InvalidPageRequestException("limit must be at least 1: " + requested);
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }
}
