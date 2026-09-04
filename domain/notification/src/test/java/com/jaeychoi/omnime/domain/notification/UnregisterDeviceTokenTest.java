package com.jaeychoi.omnime.domain.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class UnregisterDeviceTokenTest {

    private static final String TOKEN = "b2f1c0e4a9";

    private final InMemoryDeviceTokenRepository deviceTokens = new InMemoryDeviceTokenRepository();
    private final UnregisterDeviceToken unregister = new UnregisterDeviceToken(deviceTokens);

    @Test
    void releasesTheTokenSoTheNextAccountOnThatDeviceDoesNotInheritIt() {
        UUID userId = UUID.randomUUID();
        register(userId);

        unregister.unregister(userId, PushProvider.APNS, TOKEN);

        assertThat(deviceTokens.all()).isEmpty();
    }

    /** 앱이 들고 있던 토큰이 이미 다른 계정 것이 됐을 수 있다. 그 사람의 수신까지 끊지 않는다. */
    @Test
    void leavesATokenThatBelongsToSomeoneElse() {
        UUID owner = UUID.randomUUID();
        register(owner);

        unregister.unregister(UUID.randomUUID(), PushProvider.APNS, TOKEN);

        assertThat(deviceTokens.findAllByUserIdAndProvider(owner, PushProvider.APNS))
                .hasSize(1);
    }

    /** 로그아웃은 다시 시도할 수 없는 지점이다. 없는 토큰을 놓는 것으로 실패를 만들지 않는다. */
    @Test
    void acceptsATokenThatIsNotRegistered() {
        assertThatCode(() -> unregister.unregister(UUID.randomUUID(), PushProvider.APNS, "unknown"))
                .doesNotThrowAnyException();
    }

    private void register(UUID userId) {
        new RegisterDeviceToken(
                        new InMemoryActiveUsers().with(userId),
                        deviceTokens,
                        PushEnvironment.SANDBOX,
                        Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
                .register(
                        userId,
                        new DeviceTokenRegistration(
                                TOKEN, DevicePlatform.IOS, PushProvider.APNS, PushEnvironment.SANDBOX));
    }
}
