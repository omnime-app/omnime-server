package com.jaeychoi.omnime.domain.inquiry;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/** 내 문의 목록(문의함), 새것부터. 한 페이지의 상한은 여기서 씌운다 — 화면이 보낸 값을 그대로 믿으면 한 번에 전부가 가능해진다. */
@RequiredArgsConstructor
public class ListMyInquiries {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 50;

    private final InquiryInbox inbox;

    public CursorPage<InquirySummary> list(UUID userId, String cursor, Integer limit) {
        return inbox.findPage(userId, cursor, pageSize(limit));
    }

    /** 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다. */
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
