package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.consent.ConsentType;
import com.jaeychoi.omnime.domain.user.consent.UserConsent;
import com.jaeychoi.omnime.domain.user.consent.UserConsentRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 동의 이력의 경계값. 이 어댑터의 계약은 "append로 쌓고 타입별 최신 하나만 돌려준다" 하나뿐이지만,
 * <b>최신</b>의 정의가 정렬에 실려 있어 동률에서 무너진다.
 *
 * <p>인메모리 구현으로는 드러나지 않는 것이 둘이다. 하나는 {@code TIMESTAMPTZ}의 정밀도가
 * {@link Instant}보다 낮아 저장하면서 시각이 잘린다는 것이고, 다른 하나는 그렇게 잘린 두 행의 순서를
 * 무엇이 정하느냐다. Java의 {@code List}는 넣은 순서를 기억하지만 테이블에는 그런 것이 없다.
 *
 * <p>테스트를 감싸는 트랜잭션을 쓰지 않는다. 감싸 두면 저장한 엔티티가 영속성 컨텍스트에 그대로 남아
 * 조회가 DB까지 가지 않고, 저장하면서 무엇이 바뀌는지가 보이지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class UserConsentBoundaryTest {

    /** {@code user_consents.policy_version VARCHAR(32)}. */
    private static final int POLICY_VERSION_LIMIT = 32;

    private static final Instant AGREED_AT = Instant.parse("2026-09-02T00:00:00Z");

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
    private UserConsentJpaRepository userConsentJpaRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    private UserConsentRepository consents;
    private UUID userId;

    @BeforeEach
    void setUp() {
        consents = new JpaUserConsentRepository(userConsentJpaRepository);
        userId = insertUser();
    }

    @AfterEach
    void tearDown() {
        userConsentJpaRepository.deleteAll();
        userJpaRepository.deleteAll();
    }

    /** 한 번도 동의를 남기지 않은 사용자. 없음은 {@code null}이 아니라 빈 목록이다. */
    @Test
    void returnsAnEmptyListForAUserWithNoHistory() {
        assertThat(consents.findLatestByUserId(userId)).isEmpty();
    }

    /** 저장할 것이 없는 요청. 빈 {@code IN} 절이나 빈 배치로 죽지 않아야 한다. */
    @Test
    void savingAnEmptyListWritesNothing() {
        assertThat(consents.saveAll(List.of())).isEmpty();
        assertThat(userConsentJpaRepository.count()).isZero();
    }

    /** 같은 타입을 다시 저장해도 앞 행을 덮지 않는다. 법적으로 남겨야 하는 것은 마지막 상태가 아니라 이력이다. */
    @Test
    void keepsEveryRowButReturnsOnlyTheLatestPerType() {
        save(consent(ConsentType.MARKETING, true, AGREED_AT));
        save(consent(ConsentType.MARKETING, false, AGREED_AT.plusSeconds(1)));
        save(consent(ConsentType.MARKETING, true, AGREED_AT.plusSeconds(2)));

        assertThat(userConsentJpaRepository.count()).isEqualTo(3);
        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::agreed, UserConsent::agreedAt)
                .containsExactly(true, AGREED_AT.plusSeconds(2));
    }

    /** 타입마다 따로 센다. 한 타입의 최신 행이 다른 타입의 오래된 행을 가리면 안 된다. */
    @Test
    void picksTheLatestOfEveryTypeIndependently() {
        save(consent(ConsentType.AGE_14_OVER, true, AGREED_AT));
        save(consent(ConsentType.TERMS_OF_SERVICE, true, AGREED_AT));
        save(consent(ConsentType.PRIVACY_POLICY, true, AGREED_AT));
        save(consent(ConsentType.MARKETING, true, AGREED_AT));
        save(consent(ConsentType.MARKETING, false, AGREED_AT.plusSeconds(1)));

        assertThat(consents.findLatestByUserId(userId))
                .hasSize(4)
                .filteredOn(consent -> consent.type() == ConsentType.MARKETING)
                .singleElement()
                .extracting(UserConsent::agreed)
                .isEqualTo(false);
    }

    /** 철회가 마지막이면 철회가 현재 상태다. {@code agreed=false}인 행을 "없는 것"으로 건너뛰지 않는다. */
    @Test
    void letsAWithdrawalBeTheLatest() {
        save(consent(ConsentType.MARKETING, true, AGREED_AT));
        save(consent(ConsentType.MARKETING, false, AGREED_AT.plusSeconds(1)));

        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::agreed)
                .isEqualTo(false);
    }

    /** 버전이 없는 항목은 언제나 {@code null}이다. 빈 문자열로 바뀌어 돌아오면 "버전 있음"으로 읽힌다. */
    @Test
    void keepsANullPolicyVersion() {
        save(new UserConsent(userId, ConsentType.AGE_14_OVER, true, null, AGREED_AT));

        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::policyVersion)
                .isNull();
    }

    /** {@code VARCHAR(32)}의 32는 문자 수다. 한글 버전 표기가 들어와도 32자까지는 그대로 들어간다. */
    @Test
    void countsThePolicyVersionLimitInCharactersNotBytes() {
        String version = "약".repeat(POLICY_VERSION_LIMIT);

        save(new UserConsent(userId, ConsentType.TERMS_OF_SERVICE, true, version, AGREED_AT));

        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::policyVersion)
                .isEqualTo(version);
    }

    /** 조회 조건은 사용자 하나다. 다른 사람의 이력이 섞이면 남의 동의로 이 사람의 화면이 그려진다. */
    @Test
    void doesNotMixInAnotherUsersHistory() {
        UUID otherUserId = insertUser();
        save(consent(ConsentType.MARKETING, true, AGREED_AT));
        consents.saveAll(List.of(new UserConsent(otherUserId, ConsentType.MARKETING, false, null, AGREED_AT)));

        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::agreed)
                .isEqualTo(true);
    }

    /**
     * {@link Instant}는 나노초까지, {@code TIMESTAMPTZ}는 마이크로초까지 센다. 저장하면서 잘리는 자리가
     * 있으면 저장이 돌려준 값과 다시 읽은 값이 달라진다 — 동의 시각은 법적 근거라 왕복해도 같아야 한다.
     */
    @Test
    void foldsTheAgreedAtOntoTheMicrosecondGridItWillBeStoredOn() {
        Instant withNanos = Instant.parse("2026-09-02T00:00:00.123456789Z");

        save(new UserConsent(userId, ConsentType.TERMS_OF_SERVICE, true, "1.0", withNanos));

        assertThat(consents.findLatestByUserId(userId))
                .singleElement()
                .extracting(UserConsent::agreedAt)
                .as("눈금 밖 자리는 내림한다 — 동의 시각이 실제보다 뒤로 밀리면 안 된다")
                .isEqualTo(withNanos.truncatedTo(ChronoUnit.MICROS));
    }

    /**
     * 시각이 같은 두 행. 정렬의 마지막 기준이 {@code id DESC}이므로, id가 생성 순서를 담고 있어야
     * 나중에 저장한 것이 최신으로 읽힌다 — 이 저장소가 id에 {@code UuidV7}을 쓰기로 한 이유다.
     *
     * <p>한 번만 돌리면 무작위 id도 절반은 맞으므로 여러 번 돌린다. 실패하면 "동의를 눌렀는데 철회로
     * 남아 있다"가 그 확률로 일어난다는 뜻이다.
     */
    @Test
    void breaksATieOnTheSameInstantByInsertionOrder() {
        for (int attempt = 0; attempt < 20; attempt++) {
            UUID subject = insertUser();
            consents.saveAll(List.of(new UserConsent(subject, ConsentType.MARKETING, false, null, AGREED_AT)));
            consents.saveAll(List.of(new UserConsent(subject, ConsentType.MARKETING, true, null, AGREED_AT)));

            assertThat(consents.findLatestByUserId(subject))
                    .as("같은 시각이면 나중에 저장한 행이 최신이다 (%d번째)", attempt)
                    .singleElement()
                    .extracting(UserConsent::agreed)
                    .isEqualTo(true);
        }
    }

    private void save(UserConsent consent) {
        consents.saveAll(List.of(consent));
    }

    private UserConsent consent(ConsentType type, boolean agreed, Instant agreedAt) {
        return new UserConsent(userId, type, agreed, null, agreedAt);
    }

    /** 동의 이력은 사용자를 참조하므로 행이 먼저 있어야 한다. 닉네임은 유일해야 해서 id에서 만든다. */
    private UUID insertUser() {
        User user = User.create("재영-" + UUID.randomUUID(), ZoneId.of("Asia/Seoul"));
        userJpaRepository.save(UserEntity.from(user));
        return user.id();
    }
}
