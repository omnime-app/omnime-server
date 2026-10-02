package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 접수된 광고성 푸시를 실제로 보낸다. 한 번에 {@code batchSize}명씩 가져가 한 사람씩 보내고 결과를 남긴다.
 *
 * <p><b>트랜잭션을 열어 둔 채 APNs를 부르지 않는다.</b> 가져가기는 한 문장, 결과 남기기도 한 사람마다 짧게 끝나고,
 * 그 사이의 발송은 어떤 트랜잭션에도 들어 있지 않다. 몇백 명에게 보내는 동안 행을 잠가 두면 같은 표를 읽는 화면이
 * 함께 멈춘다.
 *
 * <p><b>보내기 직전에 그 사람의 야간을 다시 본다.</b> 접수와 발송 사이에 시간이 흐르고, 오후 8시 59분에 접수한
 * 캠페인이 9시를 넘겨 나갈 수 있다. 동의는 발송 입구가 다시 본다 — 그 사이에 동의를 끈 사람에게는 가지 않는다.
 *
 * <p>가져간 서버가 도중에 죽으면 그 사람들은 {@code claimTimeout} 뒤에 다른 회차가 다시 가져간다. 이미 나간 사람은
 * 발송 원장(캠페인 × 사람)이 막는다.
 */
@Slf4j
@RequiredArgsConstructor
public class DeliverMarketingPushes {

    private final MarketingCampaignRepository campaigns;
    private final MarketingPushSender sender;
    private final QuietHours quietHours;
    private final Clock clock;
    private final int batchSize;
    private final Duration claimTimeout;

    /** 한 묶음을 보내고 가져간 사람 수를 돌려준다. {@code batchSize}보다 적으면 남은 것이 없다. */
    public int deliverNextBatch() {
        Instant now = clock.instant();
        List<MarketingCampaignRepository.Claimed> batch =
                campaigns.claimPending(batchSize, now, now.minus(claimTimeout));
        for (MarketingCampaignRepository.Claimed claimed : batch) {
            MarketingDeliveryOutcome outcome = deliver(claimed);
            campaigns.recordOutcome(claimed.campaignId(), claimed.userId(), outcome, clock.instant());
        }
        return batch.size();
    }

    public int batchSize() {
        return batchSize;
    }

    /**
     * 한 사람의 실패가 묶음을 멈추지 않는다. 발송 입구는 보내지 못하면 예외를 올리는데, 그 한 사람은 실패로 남기고
     * 다음 사람으로 넘어간다 — 멈추면 뒤의 사람들은 다음 회차까지 기다리고 그 사이 야간이 될 수 있다.
     */
    private MarketingDeliveryOutcome deliver(MarketingCampaignRepository.Claimed claimed) {
        if (quietHours.isQuietFor(clock.instant(), claimed.timezone())) {
            return MarketingDeliveryOutcome.SKIPPED;
        }
        try {
            return sender.send(
                    claimed.campaignId(),
                    claimed.userId(),
                    MarketingPushDraft.finalTitleOf(claimed.title()),
                    MarketingPushDraft.finalBodyOf(claimed.body()));
        } catch (RuntimeException failure) {
            log.warn(
                    "marketing push to user {} of campaign {} failed: {}",
                    claimed.userId(),
                    claimed.campaignId(),
                    failure.getClass().getSimpleName());
            return MarketingDeliveryOutcome.FAILED;
        }
    }
}
