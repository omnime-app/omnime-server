package com.jaeychoi.omnime.domain.admin.inquiry;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 문의 목록. <b>감사 로그를 남기지 않는다</b> — 페이지를 넘길 때마다 쌓이면 정작 한 건을 열어 본
 * 기록이 그 사이에 묻힌다. 남길 것은 {@link GetAdminInquiry}가 남긴다.
 *
 * <p>그 대신 목록에 본문이 실리지 않는다({@link AdminInquirySummary}). 둘은 한 쌍이다 — 목록이
 * 내용을 실어 나르면서 기록을 남기지 않으면, 콘솔을 훑는 것만으로 전 문의를 읽고도 아무 자국이
 * 남지 않는다.
 *
 * <p>한 페이지의 상한도 같은 자리에서 온다. 화면이 요청한 값을 그대로 믿으면 <b>한 번에 전부</b>가
 * 가능해진다.
 */
@RequiredArgsConstructor
public class ListAdminInquiries {

    /** 한 페이지의 상한. 화면이 더 큰 값을 보내도 여기서 잘린다. */
    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 30;

    private final AdminInquiryRepository inquiries;

    public CursorPage<AdminInquirySummary> list(String status, String cursor, Integer size) {
        return inquiries.findPage(normalized(status), cursor, pageSize(size));
    }

    /** 공백만 있는 상태 값은 거르지 않은 것으로 본다. 그러지 않으면 아무것도 맞지 않는 조회가 돈다. */
    private static String normalized(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        return status.strip();
    }

    /** 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다. */
    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + requested);
        }
        if (requested == null) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }
}
