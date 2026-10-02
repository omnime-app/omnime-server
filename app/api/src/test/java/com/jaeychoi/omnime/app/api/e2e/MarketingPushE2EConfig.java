package com.jaeychoi.omnime.app.api.e2e;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;

/**
 * 광고성 푸시 E2E의 이음매 둘. 발송은 기록기로 막아 APNs로 나가지 않게 하고, 시계는 바꿔 끼울 수 있게 한다 — 야간
 * 잠금이 시각에 매여 있어, 시험이 도는 시각에 따라 결과가 달라지면 안 된다.
 *
 * <p>나머지 — 수신 정책, 발송 입구, 발송 원장, 저장소 — 는 전부 운영과 같은 빈이다.
 */
@TestConfiguration
class MarketingPushE2EConfig {

    @Bean
    @Primary
    RecordingPushGateway marketingRecordingPushGateway(DeviceTokenRepository deviceTokens) {
        return new RecordingPushGateway(deviceTokens);
    }

    @Bean
    @Primary
    SettableClock settableClock() {
        return new SettableClock();
    }

    /** 시험이 정한 시각을 돌려주는 시계. 앞으로만 옮긴다 — 관리자 토큰의 만료가 이 시계로 정해진다. */
    static final class SettableClock extends Clock {

        private volatile Instant now = Instant.now();

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
