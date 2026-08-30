package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import com.jaeychoi.omnime.domain.notification.PushGateway;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.infrastructure.push.PushProperties;

/**
 * APNs 자격증명이 없는 것이 기본 상태다. 키는 유료 개발자 프로그램 가입자만 만들 수 있어서 지금은
 * 어떤 환경에도 없고, 그 상태에서 서버 전체가 기동하고 돌아야 한다.
 *
 * <p>값을 <b>빈 문자열로</b> 주는 이유는 그것이 실제로 겪은 실패이기 때문이다. {@code .env}에
 * {@code STORAGE_REGION=}처럼 값 없이 적으면 {@code ${VAR:기본값}}의 기본값이 무시되고 빈 문자열이
 * 그대로 바인딩돼 기동이 죽었다. 비어 있는 것과 없는 것은 다르다.
 */
@SpringBootTest(
        properties = {
            "push.apns.enabled=",
            "push.apns.key-id=",
            "push.apns.team-id=",
            "push.apns.private-key=",
            "push.apns.topic=",
            "push.apns.environment=",
            "push.apns.token-refresh-interval="
        })
@ActiveProfiles("test")
class PushGatewayUnconfiguredTest {

    @Autowired
    private PushProperties pushProperties;

    @Autowired
    private PushGateway pushGateway;

    @Autowired
    private SendPushNotification sendPushNotification;

    @Test
    void bindsEmptyEnvironmentVariablesAsIfTheyWereAbsent() {
        assertThat(pushProperties.apns().configured()).isFalse();
        assertThat(pushProperties.apns().environment()).isNotNull();
        assertThat(pushProperties.apns().tokenRefreshInterval()).isNotNull();
    }

    /** 설정이 없으면 무동작 구현이 올라온다. 예외를 던지면 푸시와 상관없는 기능이 함께 멈춘다. */
    @Test
    void fallsBackToAGatewayThatDropsNotifications() {
        assertThat(pushGateway.getClass().getSimpleName()).isEqualTo("DisabledPushGateway");
        assertThatCode(() -> sendPushNotification.send(UUID.randomUUID(), PushNotification.of("제목", "본문")))
                .doesNotThrowAnyException();
    }
}
