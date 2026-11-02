package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

public interface MarketingCampaignRepository {

    Optional<MarketingCampaign> findByIdempotencyKey(String idempotencyKey);

    /**
     * 캠페인과 받는 사람을 <b>한 번에</b> 쓴다. 같은 열쇠의 캠페인이 이미 있으면 아무것도 쓰지 않고 그것을 돌려준다 —
     * 같은 요청이 동시에 두 번 들어와도 보내기는 한 번이다.
     */
    MarketingCampaign createIfAbsent(MarketingCampaign campaign, List<UUID> recipients);

    /** 새것부터. 읽을 수 없는 커서는 첫 페이지다. 총 건수를 함께 센다 — 보낸 기록은 많아야 수백 건이다. */
    CursorPage<MarketingCampaignSummary> findPage(String cursor, int limit);

    /**
     * 아직 보내지 않은 받는 사람을 {@code limit}명까지 <b>가져간다.</b> 가져간 사람은 다른 서버가 다시 가져가지 않는다.
     * 가져간 채 {@code staleBefore}보다 오래 결과가 없는 사람(가져간 서버가 죽음)은 다시 가져갈 수 있다 — 그때 이미
     * 나간 것은 발송 원장이 막는다.
     */
    List<Claimed> claimPending(int limit, Instant now, Instant staleBefore);

    /**
     * 한 사람의 결과를 남기고 캠페인의 수를 늘린다. 남은 사람이 없으면 캠페인을 끝낸다. 이미 결과가 있는 사람이면 아무
     * 일도 하지 않는다 — 같은 사람이 두 번 세어지지 않는다.
     */
    void recordOutcome(UUID campaignId, UUID userId, MarketingDeliveryOutcome outcome, Instant now);

    /**
     * 받은 사람이 푸시를 눌러 앱을 열었다고 남기고 캠페인의 열람 수를 하나 늘린다. <b>그 사람에게 실제로 닿은(DELIVERED)
     * 받는 사람 행이 있을 때 한 번만</b> 센다 — 받는 사람이 아니거나, 닿지 않았거나, 이미 센 사람이면 아무 일도 하지 않고
     * {@code false}다. 같은 요청이 동시에 두 번 들어와도 하나만 센다.
     */
    boolean recordOpen(UUID campaignId, UUID userId, Instant now);

    /** 가져간 받는 사람 한 명과, 보낼 문구(입력한 그대로)와, 그 사람의 시간대. */
    record Claimed(UUID campaignId, UUID userId, String title, String body, String timezone) {}
}
