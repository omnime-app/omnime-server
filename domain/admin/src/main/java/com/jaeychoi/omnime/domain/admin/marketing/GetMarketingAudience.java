package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Clock;
import java.time.Instant;

import lombok.RequiredArgsConstructor;

/**
 * 보내기 화면의 받는 사람 수. 사람을 고르거나 목록을 보여 주지 않고 <b>수만</b> 준다 — 대상은 서버가 정하고, 관리
 * 화면은 개인정보를 기본으로 가린다.
 */
@RequiredArgsConstructor
public class GetMarketingAudience {

    private final FindMarketingRecipients recipients;
    private final QuietHours quietHours;
    private final Clock clock;

    /** 대상 좁히기 조건을 함께 받는다. 보내기와 같은 조건으로 세야 확인 창의 숫자가 보내기와 맞는다. */
    public MarketingAudience get(MarketingAudienceFilter filter) {
        Instant now = clock.instant();
        return new MarketingAudience(
                recipients.at(now, false, filter).size(),
                recipients.at(now, true, filter).size(),
                quietHours,
                quietHours.sendableAt(now),
                MarketingPushDraft.TITLE_MAX_LENGTH,
                MarketingPushDraft.BODY_MAX_LENGTH);
    }
}
