package com.jaeychoi.omnime.infrastructure.persistence.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataAccessException;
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
 * 푸시 수신 주소의 경계값. {@code PushDeviceTokenPersistenceTest}가 유일성의 축이
 * {@code (provider, token)}이라는 것을 다루므로, 여기서는 <b>그 축의 양옆</b>을 건다 — 축에 걸리지 않는
 * 차이(제공자가 다름)와, 걸려서는 안 되는 차이(대소문자·공백)다.
 *
 * <p>토큰은 닉네임과 정반대로 접지 않는다. 제공자가 발급한 문자열 그대로가 주소이므로 한 글자만
 * 달라도 다른 기기이고, 접어서 하나로 보면 남의 기기로 알림이 간다. 문자열 비교 규칙은 컬럼의 collation과
 * SQL이 정하므로 실제 Postgres에 걸어야 확인된다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class DeviceTokenBoundaryTest {

    /** {@code push_device_tokens.token VARCHAR(512)}. FCM 토큰은 길이가 고정이 아니라 넉넉히 잡혀 있다. */
    private static final int TOKEN_LIMIT = 512;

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

    /**
     * 토큰 문자열은 제공자 안에서만 유일하다. 유일성의 축에서 제공자를 빼면 FCM이 중계하는 iOS 기기를
     * 등록하는 순간 APNs 등록이 사라진다.
     */
    @Test
    void keepsOneRowPerProviderForTheSameTokenString() {
        deviceTokens.register(device(userId, TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));
        deviceTokens.register(device(userId, TOKEN, PushProvider.FCM, DevicePlatform.IOS, FIRST_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(1);
        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.FCM))
                .hasSize(1);
    }

    /** 지우기도 같은 축을 본다. 제공자를 빼고 지우면 한쪽 로그아웃이 다른 쪽 수신까지 끊는다. */
    @Test
    void doesNotDeleteATokenRegisteredUnderAnotherProvider() {
        deviceTokens.register(device(userId, TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        deviceTokens.deleteByUserIdAndProviderAndToken(userId, PushProvider.FCM, TOKEN);
        deviceTokens.deleteByProviderAndToken(PushProvider.FCM, TOKEN);

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(1);
    }

    /** {@code VARCHAR(512)}의 512는 문자 수다. 바이트로 세는 곳이 있으면 여기서 잘린다. */
    @Test
    void countsTheTokenLimitInCharactersNotBytes() {
        String longest = "가".repeat(TOKEN_LIMIT);

        deviceTokens.register(device(userId, longest, PushProvider.FCM, DevicePlatform.ANDROID, FIRST_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.FCM))
                .singleElement()
                .extracting(DeviceToken::token)
                .isEqualTo(longest);
    }

    /** 한 자만 더 길어도 저장되지 않는다. 잘린 주소는 아무 기기에도 닿지 않으면서 등록된 것처럼 보인다. */
    @Test
    void rejectsATokenPastTheColumnLimit() {
        String tooLong = "a".repeat(TOKEN_LIMIT + 1);

        assertThatThrownBy(() -> deviceTokens.register(
                        device(userId, tooLong, PushProvider.FCM, DevicePlatform.ANDROID, FIRST_SEEN)))
                .isInstanceOf(DataAccessException.class);
    }

    /** 닉네임과 반대다. 대소문자만 다른 두 토큰은 서로 다른 기기의 주소이므로 접으면 안 된다. */
    @Test
    void treatsTokensThatDifferOnlyInCaseAsDifferentDevices() {
        deviceTokens.register(device(userId, "5CF1B0AA11", PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));
        deviceTokens.register(device(userId, "5cf1b0aa11", PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(2);
    }

    /** 공백도 접지 않는다. 앞뒤를 다듬어 저장하면 클라이언트가 보낸 주소와 지울 때 보내는 주소가 어긋난다. */
    @Test
    void treatsSurroundingWhitespaceAsPartOfTheToken() {
        deviceTokens.register(device(userId, " " + TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));
        deviceTokens.register(device(userId, TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(2);
        deviceTokens.deleteByUserIdAndProviderAndToken(userId, PushProvider.APNS, TOKEN);
        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .singleElement()
                .extracting(DeviceToken::token)
                .isEqualTo(" " + TOKEN);
    }

    /**
     * 같은 토큰이 다른 환경으로 다시 온 경우. 개발 빌드를 지우고 배포 빌드를 깐 기기가 그렇다. 환경이
     * 옛 값에 머물면 발송이 반대쪽 APNs 호스트로 가서 {@code BadDeviceToken}만 돌아온다.
     */
    @Test
    void movesTheEnvironmentAndPlatformOnReregistration() {
        deviceTokens.register(new DeviceToken(
                UUID.randomUUID(),
                userId,
                TOKEN,
                DevicePlatform.IOS,
                PushProvider.FCM,
                PushEnvironment.SANDBOX,
                FIRST_SEEN,
                FIRST_SEEN));

        deviceTokens.register(new DeviceToken(
                UUID.randomUUID(),
                userId,
                TOKEN,
                DevicePlatform.ANDROID,
                PushProvider.FCM,
                PushEnvironment.PRODUCTION,
                SECOND_SEEN,
                SECOND_SEEN));

        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.FCM))
                .singleElement()
                .extracting(DeviceToken::environment, DeviceToken::platform)
                .containsExactly(PushEnvironment.PRODUCTION, DevicePlatform.ANDROID);
    }

    /** 이미 없는 토큰을 놓는 요청. 로그아웃을 두 번 눌러도 남의 등록까지 건드리지 않는다. */
    @Test
    void deletesNothingForATokenThatWasNeverRegistered() {
        deviceTokens.register(device(userId, TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        assertThatCode(() -> deviceTokens.deleteByProviderAndToken(PushProvider.APNS, "9ade22bb44"))
                .doesNotThrowAnyException();
        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(1);
    }

    /**
     * 토큰이 비어 온 삭제 요청. SQL에서 {@code = NULL}은 아무 행에도 맞지 않으므로 지워지는 것이 없어야
     * 한다. 조건이 통째로 무시되어 이 사용자의 등록이 전부 사라지는 쪽이 최악이다.
     */
    @Test
    void deletesNothingWhenTheTokenIsMissing() {
        deviceTokens.register(device(userId, TOKEN, PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        assertThatCode(() -> deviceTokens.deleteByUserIdAndProviderAndToken(userId, PushProvider.APNS, null))
                .doesNotThrowAnyException();
        assertThat(deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS))
                .hasSize(1);
    }

    /** 목록은 마지막으로 본 순이다. 시각이 같은 두 기기는 순서를 가릴 수 없지만 둘 다 나와야 한다. */
    @Test
    void ordersByLastSeenAtNewestFirstAndKeepsBothWhenTheyTie() {
        DeviceToken newest =
                deviceTokens.register(device(userId, "newest", PushProvider.APNS, DevicePlatform.IOS, SECOND_SEEN));
        DeviceToken tiedFirst =
                deviceTokens.register(device(userId, "tied-1", PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));
        DeviceToken tiedSecond =
                deviceTokens.register(device(userId, "tied-2", PushProvider.APNS, DevicePlatform.IOS, FIRST_SEEN));

        List<DeviceToken> found = deviceTokens.findAllByUserIdAndProvider(userId, PushProvider.APNS);

        assertThat(found).extracting(DeviceToken::id).startsWith(newest.id());
        assertThat(found)
                .extracting(DeviceToken::id)
                .containsExactlyInAnyOrder(newest.id(), tiedFirst.id(), tiedSecond.id());
    }

    private static DeviceToken device(
            UUID userId, String token, PushProvider provider, DevicePlatform platform, Instant seenAt) {
        return new DeviceToken(
                UUID.randomUUID(), userId, token, platform, provider, PushEnvironment.SANDBOX, seenAt, seenAt);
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
