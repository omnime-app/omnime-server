package com.jaeychoi.omnime.app.api.e2e;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;

/**
 * 바깥으로 나가는 이음매 둘만 대역으로 바꾼다. 나머지 — 수신 설정 판정, 생존 확인, 발송 원장,
 * Redis pub/sub, 구독자, 탈퇴 정리 — 는 전부 운영과 같은 빈이다.
 *
 * <p>발송을 {@code @Primary}로 덮는 이유는 {@code PushConfiguration}이 자격증명이 없을 때 올리는
 * {@code DisabledPushGateway}가 아무것도 기록하지 않기 때문이다. 그것을 그대로 두면 "발송이 나가지
 * 않았다"와 "발송이 나갔는데 어댑터가 삼켰다"를 구별할 수 없다.
 *
 * <p>연동 암호화를 덮는 이유는 이 프로파일이 제공자를 전부 꺼 두기 때문이다. 운영 구현은 그때 키를
 * 읽지 않으므로, 연동 행을 저장소 포트로 심는 순간 예외가 된다.
 *
 * <p>OAuth 쪽을 덮는 이유는 방향이 반대다. 탈퇴 정리가 제공자에게 토큰 폐기를 실제로 요청하므로,
 * 덮지 않으면 이 시험이 Slack으로 나간다.
 */
@TestConfiguration
class WithdrawE2EConfig {

    @Bean
    @Primary
    RecordingPushGateway recordingPushGateway(DeviceTokenRepository deviceTokens) {
        return new RecordingPushGateway(deviceTokens);
    }

    @Bean
    @Primary
    RecordingOAuthGateway recordingOAuthGateway() {
        return new RecordingOAuthGateway();
    }

    @Bean
    @Primary
    SecretCipher passthroughSecretCipher() {
        return new PassthroughSecretCipher();
    }
}
