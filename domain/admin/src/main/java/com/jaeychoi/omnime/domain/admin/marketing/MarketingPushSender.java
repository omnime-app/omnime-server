package com.jaeychoi.omnime.domain.admin.marketing;

import java.util.UUID;

/**
 * 받는 사람 한 명에게 광고성 푸시 한 통을 보낸다.
 *
 * <p>구현은 기존 발송 입구({@code SendPushNotification})를 {@code MARKETING} 갈래로 지나야 한다. 그래야 수신 동의
 * 판정·기기 찾기·중복 방지가 다른 알림과 똑같이 걸린다. 캠페인과 사람이 한 통의 단위다 — 같은 캠페인이 같은 사람에게
 * 두 번 가지 않는다.
 */
public interface MarketingPushSender {

    MarketingDeliveryOutcome send(UUID campaignId, UUID userId, String title, String body);
}
