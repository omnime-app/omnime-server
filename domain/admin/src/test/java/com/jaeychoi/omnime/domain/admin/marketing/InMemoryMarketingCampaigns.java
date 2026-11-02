package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.CursorPage;

/** 접수와 발송 시험이 함께 쓰는 캠페인 저장소. 가져가기·결과 남기기의 규칙만 흉내 낸다. */
final class InMemoryMarketingCampaigns implements MarketingCampaignRepository {

    private final Map<UUID, MarketingCampaign> campaigns = new LinkedHashMap<>();
    private final Map<String, MarketingDeliveryOutcome> outcomes = new LinkedHashMap<>();
    private final Map<String, Boolean> claimed = new LinkedHashMap<>();
    private final Map<UUID, List<UUID>> recipients = new LinkedHashMap<>();
    private final Set<String> opened = new HashSet<>();
    private final List<String> timezones = new ArrayList<>();
    private String timezone = "Asia/Seoul";

    void timezoneOfEveryone(String timezone) {
        this.timezone = timezone;
    }

    @Override
    public Optional<MarketingCampaign> findByIdempotencyKey(String idempotencyKey) {
        return campaigns.values().stream()
                .filter(campaign -> campaign.idempotencyKey().equals(idempotencyKey))
                .findFirst();
    }

    @Override
    public MarketingCampaign createIfAbsent(MarketingCampaign campaign, List<UUID> targets) {
        Optional<MarketingCampaign> existing = findByIdempotencyKey(campaign.idempotencyKey());
        if (existing.isPresent()) {
            return existing.get();
        }
        campaigns.put(campaign.id(), campaign);
        recipients.put(campaign.id(), List.copyOf(targets));
        return campaign;
    }

    @Override
    public CursorPage<MarketingCampaignSummary> findPage(String cursor, int limit) {
        return new CursorPage<>(
                campaigns.values().stream()
                        .map(campaign -> new MarketingCampaignSummary(campaign, "op****@omnime.app"))
                        .toList(),
                null,
                false);
    }

    @Override
    public List<Claimed> claimPending(int limit, Instant now, Instant staleBefore) {
        List<Claimed> batch = new ArrayList<>();
        for (Map.Entry<UUID, List<UUID>> entry : recipients.entrySet()) {
            MarketingCampaign campaign = campaigns.get(entry.getKey());
            for (UUID userId : entry.getValue()) {
                String key = key(campaign.id(), userId);
                if (batch.size() < limit && !outcomes.containsKey(key) && !claimed.containsKey(key)) {
                    claimed.put(key, true);
                    batch.add(new Claimed(campaign.id(), userId, campaign.title(), campaign.body(), timezone));
                }
            }
        }
        return batch;
    }

    @Override
    public void recordOutcome(UUID campaignId, UUID userId, MarketingDeliveryOutcome outcome, Instant now) {
        outcomes.putIfAbsent(key(campaignId, userId), outcome);
    }

    @Override
    public boolean recordOpen(UUID campaignId, UUID userId, Instant now) {
        return outcomes.get(key(campaignId, userId)) == MarketingDeliveryOutcome.DELIVERED
                && opened.add(key(campaignId, userId));
    }

    MarketingDeliveryOutcome outcomeOf(UUID campaignId, UUID userId) {
        return outcomes.get(key(campaignId, userId));
    }

    List<UUID> recipientsOf(UUID campaignId) {
        return recipients.getOrDefault(campaignId, List.of());
    }

    int size() {
        return campaigns.size();
    }

    private static String key(UUID campaignId, UUID userId) {
        return campaignId + ":" + userId;
    }
}
