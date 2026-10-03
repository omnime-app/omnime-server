package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsField;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsPatch;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 알림 설정의 경계값. 이 테이블에서 위험한 것은 boolean이 아니라 <b>시각</b>이다 —
 * {@code marketing_agreed_at} 하나가 마케팅 수신 동의의 유일한 진실이자 정보통신망법상 근거라,
 * 있음/없음과 값 자체가 모두 왕복에서 살아남아야 한다.
 *
 * <p>{@code NotificationSettingsSchemaTest}가 마이그레이션이 두 컬럼을 어떻게 합쳤는지를 다루므로
 * 여기서는 합쳐진 뒤의 어댑터 계약만 본다.
 *
 * <p>테스트를 감싸는 트랜잭션을 쓰지 않는다. 감싸 두면 저장한 엔티티가 영속성 컨텍스트에 그대로 남아
 * 조회가 그 객체를 돌려주므로, 저장하면서 값이 바뀌는지를 볼 수 없다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class NotificationSettingsBoundaryTest {

    private static final Instant AGREED_AT = Instant.parse("2026-09-02T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private NotificationSettingsJpaRepository notificationSettingsJpaRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private NotificationSettingsRepository notificationSettings;
    private UUID userId;

    @BeforeEach
    void setUp() {
        notificationSettings = new JpaNotificationSettingsRepository(notificationSettingsJpaRepository);
        userId = insertUser();
    }

    @AfterEach
    void tearDown() {
        notificationSettingsJpaRepository.deleteAll();
        userJpaRepository.deleteAll();
    }

    /** 아직 저장한 적 없는 사용자. 기본값을 어댑터가 지어내지 않는다 — 그 판단은 유스케이스 것이다. */
    @Test
    void reportsNoSettingsForAUserThatNeverSavedAny() {
        assertThat(notificationSettings.findByUserId(userId)).isEmpty();
    }

    /** 저장은 최초든 변경이든 하나의 upsert다. 사용자당 행이 둘이 되면 어느 쪽이 설정인지 알 수 없다. */
    @Test
    void keepsOneRowPerUserAcrossRepeatedSaves() {
        notificationSettings.apply(NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, null)));
        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, false, AGREED_AT)));

        assertThat(notificationSettingsJpaRepository.count()).isEqualTo(1);
        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(found -> assertThat(found.pushEnabled()).isFalse());
    }

    /**
     * 갈래 넷은 서로 다른 컬럼이다. 매핑이 어긋나면 사용자가 끈 갈래 대신 켜 둔 갈래가 꺼지는데,
     * 값이 전부 boolean이라 잘못 이어져도 저장과 조회는 조용히 성공한다.
     */
    @Test
    void keepsEachCategoryInItsOwnColumn() {
        notificationSettings.apply(NotificationSettingsPatch.replacing(
                new NotificationSettings(userId, true, false, true, false, true, true, null)));

        assertThat(notificationSettings.findByUserId(userId)).hasValueSatisfying(found -> {
            assertThat(found.connectedSourceEnabled()).isFalse();
            assertThat(found.requestedAnalysisEnabled()).isTrue();
            assertThat(found.eventReminderEnabled()).isFalse();
            assertThat(found.heldRequestEnabled()).isTrue();
        });
    }

    /**
     * 모임 갈래는 자기 칸만 쓴다. 그것만 끄는 패치가 다른 갈래를 건드리지 않고, 다시 켜는 패치가 그대로 돌아와야 한다 — 설정
     * 화면의 "모임" 줄이 이 왕복 하나에 걸려 있다.
     */
    @Test
    void writesTheTeamCategoryOnItsOwnAndReadsItBack() {
        notificationSettings.apply(NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, null)));

        NotificationSettings off = notificationSettings.apply(new NotificationSettingsPatch(
                new NotificationSettings(userId, true, true, true, true, true, true, null, true, false),
                Set.of(NotificationSettingsField.TEAM_ENABLED)));

        assertThat(off.teamEnabled()).isFalse();
        assertThat(off.sharedChallengeEnabled()).isTrue();
        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(found -> assertThat(found.teamEnabled()).isFalse());

        notificationSettings.apply(new NotificationSettingsPatch(
                new NotificationSettings(userId, true, true, true, true, true, true, null, false, true),
                Set.of(NotificationSettingsField.TEAM_ENABLED)));

        assertThat(notificationSettings.findByUserId(userId)).hasValueSatisfying(found -> {
            assertThat(found.teamEnabled()).isTrue();
            assertThat(found.sharedChallengeEnabled()).isTrue();
        });
    }

    /** 비어 있는 동의 시각은 미동의다. 빈 값이 시각으로 채워져 돌아오면 동의한 적 없는 사람이 동의자가 된다. */
    @Test
    void readsBackANullMarketingAgreement() {
        notificationSettings.apply(NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, null)));

        assertThat(notificationSettings.findByUserId(userId)).hasValueSatisfying(found -> {
            assertThat(found.marketingAgreedAt()).isNull();
            assertThat(found.marketingEnabled()).isFalse();
        });
    }

    /** {@code TIMESTAMPTZ}는 마이크로초까지 센다. 그 자리까지는 저장하고 읽어도 값이 그대로여야 한다. */
    @Test
    void keepsMicrosecondPrecision() {
        Instant withMicros = Instant.parse("2026-09-02T00:00:00.123456Z");

        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, withMicros)));

        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(
                        found -> assertThat(found.marketingAgreedAt()).isEqualTo(withMicros));
    }

    /**
     * {@link Instant}는 나노초까지 센다. 저장하면서 잘리는 자리가 있으면 저장이 돌려준 값과 다시 읽은
     * 값이 달라진다 — 동의 시각은 법적 근거라 왕복해도 같아야 한다.
     */
    @Test
    void foldsTheMarketingConsentOntoTheMicrosecondGridItWillBeStoredOn() {
        Instant withNanos = Instant.parse("2026-09-02T00:00:00.123456789Z");

        NotificationSettings saved = notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, withNanos)));

        assertThat(saved.marketingAgreedAt())
                .as("저장이 돌려준 값이 이미 접혀 있어야 다시 읽은 값과 갈리지 않는다")
                .isEqualTo(withNanos.truncatedTo(ChronoUnit.MICROS));
        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(
                        found -> assertThat(found.marketingAgreedAt()).isEqualTo(saved.marketingAgreedAt()));
    }

    /** 시각 컬럼의 양 끝. 1970년과 먼 미래가 모두 그대로 왕복해야 오래된 계정의 동의 시각이 살아남는다. */
    @Test
    void acceptsTheEpochAndAFarFutureInstant() {
        UUID farFuture = insertUser();
        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, Instant.EPOCH)));
        notificationSettings.apply(NotificationSettingsPatch.replacing(
                NotificationSettings.of(farFuture, true, Instant.parse("2999-12-31T23:59:59Z"))));

        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(
                        found -> assertThat(found.marketingAgreedAt()).isEqualTo(Instant.EPOCH));
        assertThat(notificationSettings.findByUserId(farFuture))
                .hasValueSatisfying(found ->
                        assertThat(found.marketingAgreedAt()).isEqualTo(Instant.parse("2999-12-31T23:59:59Z")));
    }

    /**
     * {@code replacing} 패치는 준 설정으로 행을 통째로 대체한다. 시각을 비운 설정을 넘기면 동의는
     * 철회된다 — 어느 칸만 쓸지는 패치가 정하고 어댑터가 되살려 주지 않는다.
     */
    @Test
    void overwritesTheWholeRowRatherThanMerging() {
        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, AGREED_AT)));

        notificationSettings.apply(NotificationSettingsPatch.replacing(NotificationSettings.of(userId, false, null)));

        assertThat(notificationSettings.findByUserId(userId))
                .hasValueSatisfying(
                        found -> assertThat(found.marketingAgreedAt()).isNull());
    }

    /** 설정은 사용자에 종속된다. 없는 사용자 앞으로 남은 설정은 아무도 읽지 못하는 채 동의 이력만 남긴다. */
    @Test
    void refusesSettingsForAUserThatDoesNotExist() {
        assertThatThrownBy(() -> notificationSettings.apply(NotificationSettingsPatch.replacing(
                        NotificationSettings.of(UUID.randomUUID(), true, AGREED_AT))))
                .isInstanceOf(DataAccessException.class);
    }

    /** 탈퇴하면 마케팅 동의 시각도 함께 사라져야 한다. 다른 테이블과 같은 규칙이다. */
    @Test
    void goesAwayWithTheUser() {
        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, AGREED_AT)));

        jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);

        assertThat(notificationSettings.findByUserId(userId)).isEmpty();
    }

    /**
     * {@code updated_at}은 이 행이 마지막으로 바뀐 시각이다. V19가 마케팅 동의 시각을 복구할 때 유일한
     * 근사치로 쓴 값이기도 하다. 삽입 시각에 멈춰 있으면 그 이름이 가리키는 것이 없어진다.
     */
    @Test
    void stampsUpdatedAtWhenTheSettingsChange() {
        notificationSettings.apply(NotificationSettingsPatch.replacing(NotificationSettings.of(userId, true, null)));
        OffsetDateTime afterInsert = updatedAtOf(userId);

        notificationSettings.apply(
                NotificationSettingsPatch.replacing(NotificationSettings.of(userId, false, AGREED_AT)));

        assertThat(updatedAtOf(userId)).isAfter(afterInsert);
    }

    private OffsetDateTime updatedAtOf(UUID owner) {
        return jdbcTemplate.queryForObject(
                "SELECT updated_at FROM notification_settings WHERE user_id = ?", OffsetDateTime.class, owner);
    }

    /** 설정은 사용자를 참조하므로 행이 먼저 있어야 한다. 닉네임은 유일해야 해서 id에서 만든다. */
    private UUID insertUser() {
        User user = User.create("재영-" + UUID.randomUUID(), ZoneId.of("Asia/Seoul"));
        userJpaRepository.save(UserEntity.from(user));
        return user.id();
    }
}
