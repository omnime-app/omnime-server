package com.jaeychoi.omnime.app.api.e2e;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.PushProvider;

/**
 * {@link PushGateway} 자리에 끼워 넣는 기록용 대역. <b>밖으로 나가는 호출을 하나도 만들지 않는다</b> —
 * APNs에 실제로 보내는 대신 무엇을 향해 보냈을지를 적어 둔다.
 *
 * <p>{@code ApnsPushGateway}가 가장 먼저 하는 일이 사용자 id를 기기 토큰 목록으로 펼치는 것이므로 그
 * 한 걸음만 그대로 따라 한다. 도메인이 "이 사용자에게 보낸다"고 말한 순간에 <b>실제로 배달 주소가
 * 남아 있었는지</b>를 알아야 하고, 그것은 발송 호출이 있었다는 사실과 별개의 물음이다.
 */
final class RecordingPushGateway implements PushGateway {

    private final DeviceTokenRepository deviceTokens;
    private final List<Delivery> deliveries = new CopyOnWriteArrayList<>();

    RecordingPushGateway(DeviceTokenRepository deviceTokens) {
        this.deviceTokens = deviceTokens;
    }

    @Override
    public PushDelivery send(UUID userId, PushNotification notification) {
        List<String> tokens = deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS).stream()
                .map(DeviceToken::token)
                .toList();
        deliveries.add(new Delivery(userId, notification, tokens));
        return new PushDelivery(tokens.size(), tokens.size());
    }

    List<Delivery> deliveriesTo(UUID userId) {
        return deliveries.stream()
                .filter(delivery -> delivery.userId().equals(userId))
                .toList();
    }

    void clear() {
        deliveries.clear();
    }

    /**
     * 게이트웨이가 받은 발송 한 건.
     *
     * @param deviceTokens 그 순간 이 사용자에게 실제로 남아 있던 APNs 토큰. 비어 있으면 발송 호출은
     *     있었지만 보낼 기기가 없었다는 뜻이다
     */
    record Delivery(UUID userId, PushNotification notification, List<String> deviceTokens) {}
}
