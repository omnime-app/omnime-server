package com.jaeychoi.omnime.app.api.config;

import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.admin.marketing.MarketingDeliveryOutcome;
import com.jaeychoi.omnime.domain.admin.marketing.MarketingPushSender;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;

import lombok.RequiredArgsConstructor;

/**
 * 광고성 푸시를 기존 발송 입구로 보낸다. {@code MARKETING} 갈래라 보내기 직전에 수신 동의를 한 번 더 보고, 기기 찾기와
 * 중복 방지(캠페인 × 사람)도 다른 알림과 똑같이 걸린다. <b>다시 보내지 않는다</b>(at-most-once) — 같은 광고가 두 번 뜨는 것이 한 번
 * 빠지는 것보다 나빠, {@code PushRetryPolicy}가 광고 갈래의 만료를 처음 보내는 순간으로 둔다.
 *
 * <p>{@code type}은 {@code marketing}이다. 앱은 모르는 {@code type}을 배너로만 띄우고 누르면 앱을 연다(2026-10-02
 * 결정 Q2: 앱 열기만). 해석 결과({@code interpretation.completed})·일정({@code scheduleId})·보관함({@code
 * held_request_available})이 쓰는 키와 겹치지 않게 그 키들을 싣지 않는다 — 겹치면 앱이 광고를 눌렀는데 남의 화면을
 * 연다.
 */
@RequiredArgsConstructor
final class NotificationMarketingPushSender implements MarketingPushSender {

    static final String TYPE = "marketing";

    private final SendPushNotification sendPushNotification;

    @Override
    public MarketingDeliveryOutcome send(UUID campaignId, UUID userId, String title, String body) {
        PushNotification notification =
                new PushNotification(title, body, Map.of("type", TYPE, "campaignId", campaignId.toString()));
        return switch (sendPushNotification.send(
                userId, NotificationCategory.MARKETING, NotificationKey.marketingCampaign(campaignId), notification)) {
            case DELIVERED -> MarketingDeliveryOutcome.DELIVERED;
            case UNDELIVERED -> MarketingDeliveryOutcome.FAILED;
                // 광고는 트랜잭션 밖에서 보내 결과를 곧바로 받는다. 커밋 뒤로 미뤄졌다면 닿았는지 모르니 닿았다고 세지 않는다.
            case QUEUED -> MarketingDeliveryOutcome.FAILED;
            case SKIPPED -> MarketingDeliveryOutcome.SKIPPED;
        };
    }
}
