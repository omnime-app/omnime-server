package com.jaeychoi.omnime.domain.admin.marketing;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 광고성 푸시 한 번. 누가 언제 무엇을 몇 명에게 보냈는지의 기록이고 <b>지우지 않는다.</b>
 *
 * <p>제목·본문은 입력한 그대로 둔다. 실제로 나간 문구는 {@link #finalTitle}·{@link #finalBody}가 같은 규칙으로 다시
 * 만든다 — 규칙이 하나라 저장한 값과 나간 값이 어긋나지 않는다.
 *
 * <p>{@code targeted}는 보내기를 누른 순간 정한 받는 사람 수이고 바뀌지 않는다. {@code delivered}(APNs가 받음)·
 * {@code failed}(어느 기기도 받지 않음)·{@code skipped}(그 사이 동의를 끄거나 야간이 됨)는 보내면서 늘어난다.
 */
public record MarketingCampaign(
        UUID id,
        String title,
        String body,
        boolean test,
        MarketingAudienceFilter filter,
        UUID requestedBy,
        String idempotencyKey,
        MarketingCampaignStatus status,
        long targeted,
        long delivered,
        long failed,
        long skipped,
        long opened,
        Instant createdAt) {

    public static MarketingCampaign start(
            MarketingPushDraft draft,
            boolean test,
            MarketingAudienceFilter filter,
            UUID requestedBy,
            String idempotencyKey,
            long targeted,
            Instant now) {
        return new MarketingCampaign(
                UuidV7.generate(),
                draft.title(),
                draft.body(),
                test,
                filter,
                requestedBy,
                idempotencyKey,
                MarketingCampaignStatus.SENDING,
                targeted,
                0,
                0,
                0,
                0,
                now);
    }

    public String finalTitle() {
        return MarketingPushDraft.finalTitleOf(title);
    }

    public String finalBody() {
        return MarketingPushDraft.finalBodyOf(body);
    }
}
