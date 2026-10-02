package com.jaeychoi.omnime.infrastructure.push;

import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;

import lombok.extern.slf4j.Slf4j;

/**
 * APNs 설정이 없을 때 자리를 지키는 구현.
 *
 * <p>설정이 없는 것은 사고가 아니다. APNs 키는 유료 개발자 프로그램 가입자만 만들 수 있어서, 지금은
 * 어떤 환경에도 자격증명이 없다. 기동에서 막으면 푸시와 상관없는 모든 기능이 함께 멈춘다.
 *
 * <p>대신 조용히 넘기지도 않는다. 발송이 필요했다는 사실은 남겨야, 나중에 "왜 안 왔지"를 로그에서
 * 확인할 수 있다.
 */
@Slf4j
final class DisabledPushGateway implements PushGateway {

    @Override
    public PushDelivery send(UUID userId, PushNotification notification) {
        log.info("APNs is not configured; dropped a push notification for user {}", userId);
        return PushDelivery.NONE;
    }
}
