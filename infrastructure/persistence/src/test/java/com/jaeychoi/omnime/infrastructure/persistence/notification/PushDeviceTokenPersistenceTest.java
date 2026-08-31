package com.jaeychoi.omnime.infrastructure.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.notification.DevicePlatform;
import com.jaeychoi.omnime.domain.notification.DeviceToken;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.notification.PushEnvironment;
import com.jaeychoi.omnime.domain.notification.PushProvider;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 유일성의 축이 {@code (provider, token)}이라는 것을 실제 Postgres에 걸어 확인한다. 축이 사용자까지
 * 포함하면 한 기기에 두 계정이 거쳐 갈 때 행이 둘이 되고, 앞 계정 앞으로 온 알림이 지금 그 기기를 쓰는
 * 사람 화면에 뜬다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class PushDeviceTokenPersistenceTest {

    private static final String TOKEN = "5cf1b0aa11";
    private static final Instant FIRST_SEEN = Instant.parse("2026-08-31T00:00:00Z");
    private static final Instant SECOND_SEEN = Instant.parse("2026-09-05T00:00:00Z");

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(PostgresImage.NAME);

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> true);
        registry.add("spring.flyway.locations", MigrationLocations::property);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private PushDeviceTokenJpaRepository deviceTokenJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager entityManager;

    private DeviceTokenRepository deviceTokens;
    private UUID userId;

    @BeforeEach
    void setUp() {
        deviceTokens =
                new JpaDeviceTokenRepository(deviceTokenJpaRepository, new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    @Test
    void updatesTheExistingRowWhenTheSameDeviceRegistersAgain() {
        DeviceToken first = deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));

        DeviceToken second = deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, SECOND_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .singleElement()
                .extracting(DeviceToken::id, DeviceToken::registeredAt, DeviceToken::lastSeenAt)
                .containsExactly(first.id(), FIRST_SEEN, SECOND_SEEN);
        assertThat(second.id()).isEqualTo(first.id());
    }

    /** 로그아웃하며 놓지 않은 토큰의 마지막 방어선. 재등록이 소유자를 옮겨 앞 계정의 수신이 끊긴다. */
    @Test
    void movesTheDeviceToTheAccountThatRegisteredItLast() {
        UUID previousOwner = userId;
        UUID newOwner = insertUser();
        deviceTokens.register(device(previousOwner, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));

        deviceTokens.register(device(newOwner, TOKEN, PushEnvironment.SANDBOX, SECOND_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(previousOwner, PushProvider.APNS))
                .isEmpty();
        assertThat(deviceTokens.findAllByUserIdAndProvider(newOwner, PushProvider.APNS))
                .hasSize(1);
    }

    /** 한 사람이 기기를 여럿 쓴다. 토큰이 다르면 행도 다르다. */
    @Test
    void keepsOneRowPerDeviceOfTheSameUser() {
        deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));
        deviceTokens.register(device(userId, "9ade22bb44", PushEnvironment.PRODUCTION, FIRST_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(2);
    }

    @Test
    void deletesOnlyTheCallersOwnToken() {
        deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));

        deviceTokens.deleteByUserIdAndProviderAndToken(insertUser(), PushProvider.APNS, TOKEN);

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(1);

        deviceTokens.deleteByUserIdAndProviderAndToken(userId, PushProvider.APNS, TOKEN);

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .isEmpty();
    }

    /** 제공자가 죽었다고 답한 토큰은 소유자를 묻지 않고 지운다. */
    @Test
    void deletesATokenTheProviderRejectedWithoutKnowingWhoOwnsIt() {
        deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));

        deviceTokens.deleteByProviderAndToken(PushProvider.APNS, TOKEN);

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .isEmpty();
    }

    /** 탈퇴하면 그 사람의 수신 주소도 함께 사라져야 한다. 다른 테이블과 같은 규칙이다. */
    @Test
    void goesAwayWithTheUser() {
        deviceTokens.register(device(userId, TOKEN, PushEnvironment.SANDBOX, FIRST_SEEN));

        entityManager
                .createNativeQuery("DELETE FROM users WHERE id = :id")
                .setParameter("id", userId)
                .executeUpdate();

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .isEmpty();
    }

    private static DeviceToken device(UUID userId, String token, PushEnvironment environment, Instant seenAt) {
        return new DeviceToken(
                UUID.randomUUID(), userId, token, DevicePlatform.IOS, PushProvider.APNS, environment, seenAt, seenAt);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        entityManager
                .createNativeQuery("INSERT INTO users (id, nickname, timezone) VALUES (:id, :nickname, :timezone)")
                .setParameter("id", id)
                .setParameter("nickname", "재영-" + id)
                .setParameter("timezone", "Asia/Seoul")
                .executeUpdate();
        return id;
    }
}
