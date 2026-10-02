package com.jaeychoi.omnime.domain.admin.marketing;

import com.jaeychoi.omnime.support.common.CursorPage;
import com.jaeychoi.omnime.support.common.PageRequest;

import lombok.RequiredArgsConstructor;

/**
 * 보낸 기록. 새것부터 커서로 넘긴다. 감사 로그를 남기지 않는다 — 사용자 개인정보가 실리지 않고, 보낸 사실은 보낼 때
 * 이미 남았다.
 */
@RequiredArgsConstructor
public class ListMarketingCampaigns {

    public static final int MAX_PAGE_SIZE = 50;

    private static final int DEFAULT_PAGE_SIZE = 20;

    private final MarketingCampaignRepository campaigns;

    public CursorPage<MarketingCampaignSummary> list(String cursor, Integer size) {
        return campaigns.findPage(cursor, pageSize(size));
    }

    /** 0 이하는 틀린 요청이라 400이다(다른 목록과 같게). 상한을 넘는 것은 상한까지 준다. */
    private static int pageSize(Integer requested) {
        if (requested != null && requested < 1) {
            throw new PageRequest.InvalidPageRequestException("size must be at least 1: " + requested);
        }
        return requested == null ? DEFAULT_PAGE_SIZE : Math.min(requested, MAX_PAGE_SIZE);
    }
}
