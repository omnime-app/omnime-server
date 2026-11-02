package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 앱이 알려 온 "광고성 푸시를 눌러 앱을 열었다". 캠페인별 열람 수가 된다.
 *
 * <p><b>앱이 보낸 값을 믿지 않는다.</b> 캠페인 id는 앱이 푸시에서 읽어 보내는 값이라 아무 값이나 올 수 있다. 그래서 그
 * 사람이 그 캠페인의 받는 사람이고 실제로 닿았을 때만 세고, 한 사람은 한 번만 센다 — 판정은 저장소의 조건부 UPDATE 한 번이다.
 * 세지 않은 경우에도 오류로 돌려주지 않는다. 앱은 결과를 볼 일이 없고, 오류로 가르면 남의 캠페인이 있는지를 알려 주는 길이
 * 된다.
 */
@RequiredArgsConstructor
public class RecordMarketingPushOpen {

    private final MarketingCampaignRepository campaigns;
    private final Clock clock;

    /** 새로 셌으면 {@code true}. */
    public boolean record(UUID userId, UUID campaignId) {
        return campaigns.recordOpen(campaignId, userId, clock.instant());
    }
}
