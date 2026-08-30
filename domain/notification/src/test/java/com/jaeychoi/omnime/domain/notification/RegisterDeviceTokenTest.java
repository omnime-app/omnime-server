package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RegisterDeviceTokenTest {

    private static final Instant FIRST_SEEN = Instant.parse("2026-08-31T00:00:00Z");
    private static final Instant SECOND_SEEN = Instant.parse("2026-09-05T00:00:00Z");
    private static final String TOKEN = "b2f1c0e4a9";

    private final InMemoryDeviceTokenRepository deviceTokens = new InMemoryDeviceTokenRepository();

    @Test
    void keepsOneRowWhenTheSameDeviceRegistersAgain() {
        UUID userId = UUID.randomUUID();

        DeviceToken first = register(FIRST_SEEN).register(userId, registration(PushEnvironment.SANDBOX));
        DeviceToken second = register(SECOND_SEEN).register(userId, registration(PushEnvironment.SANDBOX));

        assertThat(deviceTokens.all()).hasSize(1);
        assertThat(second.id()).as("이미 있는 등록의 id는 바뀌지 않는다").isEqualTo(first.id());
        assertThat(second.registeredAt()).isEqualTo(FIRST_SEEN);
        assertThat(second.lastSeenAt())
                .as("오래 다시 오지 않은 토큰을 지우려면 마지막으로 본 시각이 갱신돼야 한다")
                .isEqualTo(SECOND_SEEN);
    }

    /**
     * 한 기기를 두 계정이 거쳐 가는 경우. 행이 둘이 되면 앞 계정 앞으로 온 알림이 지금 쓰는 사람의
     * 화면에 뜬다.
     */
    @Test
    void movesTheDeviceToTheAccountThatRegisteredItLast() {
        UUID previousOwner = UUID.randomUUID();
        UUID newOwner = UUID.randomUUID();

        register(FIRST_SEEN).register(previousOwner, registration(PushEnvironment.SANDBOX));
        register(SECOND_SEEN).register(newOwner, registration(PushEnvironment.SANDBOX));

        assertThat(deviceTokens.findAllByUserIdAndProvider(previousOwner, PushProvider.APNS))
                .isEmpty();
        assertThat(deviceTokens.findAllByUserIdAndProvider(newOwner, PushProvider.APNS))
                .hasSize(1);
    }

    @Test
    void fillsInTheServerDefaultEnvironmentWhenTheRequestDoesNotSayOne() {
        DeviceToken registered = register(FIRST_SEEN).register(UUID.randomUUID(), registration(null));

        assertThat(registered.environment()).isEqualTo(PushEnvironment.SANDBOX);
    }

    @Test
    void keepsTheEnvironmentTheRequestAsksFor() {
        DeviceToken registered =
                register(FIRST_SEEN).register(UUID.randomUUID(), registration(PushEnvironment.PRODUCTION));

        assertThat(registered.environment()).isEqualTo(PushEnvironment.PRODUCTION);
    }

    /** 토큰 값이 예외 메시지를 타고 로그로 나가면 안 된다. */
    @Test
    void rejectsABlankTokenWithoutQuotingIt() {
        assertThatThrownBy(() -> new DeviceTokenRegistration(
                        "   ", DevicePlatform.IOS, PushProvider.APNS, PushEnvironment.SANDBOX))
                .isInstanceOf(InvalidDeviceTokenException.class);
    }

    @Test
    void doesNotPutTheTokenInToString() {
        DeviceToken registered =
                register(FIRST_SEEN).register(UUID.randomUUID(), registration(PushEnvironment.SANDBOX));

        assertThat(registered.toString()).doesNotContain(TOKEN);
    }

    private RegisterDeviceToken register(Instant now) {
        return new RegisterDeviceToken(deviceTokens, PushEnvironment.SANDBOX, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static DeviceTokenRegistration registration(PushEnvironment environment) {
        return new DeviceTokenRegistration(TOKEN, DevicePlatform.IOS, PushProvider.APNS, environment);
    }
}
