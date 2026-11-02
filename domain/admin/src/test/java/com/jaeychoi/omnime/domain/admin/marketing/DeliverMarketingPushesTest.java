package com.jaeychoi.omnime.domain.admin.marketing;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 뒤에서 나눠 보내는 쪽. 나갈 문구, 야간 재확인, 한 사람의 실패가 묶음을 멈추지 않는지를 본다. */
class DeliverMarketingPushesTest {

    private static final Instant SEOUL_NOON = Instant.parse("2026-10-02T12:00:00+09:00");

    private final InMemoryMarketingCampaigns campaigns = new InMemoryMarketingCampaigns();
    private final List<String> sent = new ArrayList<>();

    @Test
    @DisplayName("규정 문구를 붙여 한 사람씩 보내고 결과를 남긴다")
    void sendsTheFinalCopyToEachRecipientAndRecordsTheOutcome() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        MarketingCampaign campaign = campaign(List.of(first, second));
        MarketingPushSender sender = (campaignId, userId, title, body) -> {
            sent.add(userId + "|" + title + "|" + body);
            return MarketingDeliveryOutcome.DELIVERED;
        };

        int processed = deliver(sender, 10).deliverNextBatch();

        assertThat(processed).isEqualTo(2);
        assertThat(sent).containsExactly(first + "|(광고) 제목|본문\n수신거부: 설정 › 알림", second + "|(광고) 제목|본문\n수신거부: 설정 › 알림");
        assertThat(campaigns.outcomeOf(campaign.id(), first)).isEqualTo(MarketingDeliveryOutcome.DELIVERED);
    }

    @Test
    @DisplayName("묶음 크기만큼만 가져가고 나머지는 다음 회차가 이어 간다")
    void takesOnlyOneBatchAtATime() {
        campaign(List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
        DeliverMarketingPushes deliver = deliver((c, u, t, b) -> MarketingDeliveryOutcome.DELIVERED, 2);

        assertThat(deliver.deliverNextBatch()).isEqualTo(2);
        assertThat(deliver.deliverNextBatch()).isEqualTo(1);
        assertThat(deliver.deliverNextBatch()).isZero();
    }

    /** 접수와 발송 사이에 시간이 흐른다. 보내기 직전에 그 사람이 야간이면 보내지 않는다. */
    @Test
    @DisplayName("보내기 직전 그 사람의 시간대가 야간이면 보내지 않고 건너뛴다")
    void skipsARecipientWhoseNightBeganMeanwhile() {
        UUID user = UUID.randomUUID();
        MarketingCampaign campaign = campaign(List.of(user));
        campaigns.timezoneOfEveryone("America/New_York");

        deliver(
                        (c, u, t, b) -> {
                            sent.add(u.toString());
                            return MarketingDeliveryOutcome.DELIVERED;
                        },
                        10)
                .deliverNextBatch();

        assertThat(sent).isEmpty();
        assertThat(campaigns.outcomeOf(campaign.id(), user)).isEqualTo(MarketingDeliveryOutcome.SKIPPED);
    }

    @Test
    @DisplayName("한 사람의 발송이 죽어도 실패로 남기고 다음 사람에게 보낸다")
    void keepsGoingAfterOneRecipientFails() {
        UUID broken = UUID.randomUUID();
        UUID fine = UUID.randomUUID();
        MarketingCampaign campaign = campaign(List.of(broken, fine));
        MarketingPushSender sender = (campaignId, userId, title, body) -> {
            if (userId.equals(broken)) {
                throw new IllegalStateException("gateway is down");
            }
            return MarketingDeliveryOutcome.DELIVERED;
        };

        deliver(sender, 10).deliverNextBatch();

        assertThat(campaigns.outcomeOf(campaign.id(), broken)).isEqualTo(MarketingDeliveryOutcome.FAILED);
        assertThat(campaigns.outcomeOf(campaign.id(), fine)).isEqualTo(MarketingDeliveryOutcome.DELIVERED);
    }

    private MarketingCampaign campaign(List<UUID> recipients) {
        MarketingCampaign campaign = MarketingCampaign.start(
                new MarketingPushDraft("제목", "본문"),
                false,
                MarketingAudienceFilter.NONE,
                UUID.randomUUID(),
                UUID.randomUUID().toString(),
                recipients.size(),
                SEOUL_NOON);
        return campaigns.createIfAbsent(campaign, recipients);
    }

    private DeliverMarketingPushes deliver(MarketingPushSender sender, int batchSize) {
        return new DeliverMarketingPushes(
                campaigns,
                sender,
                QuietHours.STANDARD,
                Clock.fixed(SEOUL_NOON, ZoneOffset.UTC),
                batchSize,
                Duration.ofMinutes(5));
    }
}
