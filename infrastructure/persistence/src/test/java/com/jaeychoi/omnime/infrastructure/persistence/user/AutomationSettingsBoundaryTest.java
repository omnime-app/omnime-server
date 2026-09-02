package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.Map;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsRepository;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.infrastructure.persistence.MigrationLocations;
import com.jaeychoi.omnime.infrastructure.persistence.PostgresImage;

/**
 * 자동화 설정의 경계값. 이 어댑터는 한 애그리게이트를 <b>두 테이블</b>에 나눠 쓴다 — 기본 설정 한 행과
 * 출처별 재정의 여러 행이고, 저장은 재정의를 통째로 지우고 다시 넣는 방식이다. 위험한 자리가 그
 * "통째로"에 있다.
 *
 * <p>비어 있음의 자리가 셋이라 서로 다른 뜻인데 코드에서는 같은 모양이다. <b>설정 자체가 없는 것</b>은
 * 아직 한 번도 저장하지 않은 사용자고, <b>재정의가 비어 있는 것</b>은 모든 출처가 기본 모드를 따른다는
 * 뜻이며, <b>지우는 범위가 비어 있는 것</b>은 아무 것도 안 지운다는 뜻이다. 셋을 섞으면 남의 재정의를
 * 지우거나, 지웠어야 할 재정의가 남아 사용자가 끈 자동 반영이 계속 돈다.
 *
 * <p>테스트를 감싸는 트랜잭션을 쓰지 않는다. 어댑터가 자기 {@link TransactionTemplate}로 지우기와
 * 넣기를 묶으므로, 바깥 트랜잭션이 있으면 그 경계가 테스트 것으로 대체돼 실제와 다른 것을 본다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AutomationSettingsBoundaryTest {

    /** {@code automation_source_overrides.source_kind VARCHAR(32)}. V38이 provider_key와 맞춘 길이다. */
    private static final int SOURCE_KEY_LIMIT = 32;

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
    private AutomationSettingsJpaRepository automationSettingsJpaRepository;

    @Autowired
    private AutomationSourceOverrideJpaRepository sourceOverrideJpaRepository;

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private AutomationSettingsRepository settings;
    private UUID userId;

    @BeforeEach
    void setUp() {
        settings = new JpaAutomationSettingsRepository(
                automationSettingsJpaRepository,
                sourceOverrideJpaRepository,
                new TransactionTemplate(transactionManager));
        userId = insertUser();
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM automation_source_overrides");
        automationSettingsJpaRepository.deleteAll();
        userJpaRepository.deleteAll();
    }

    /** 아직 한 번도 저장하지 않은 사용자. 기본값을 여기서 지어내지 않는다 — 그 판단은 유스케이스 것이다. */
    @Test
    void reportsNoSettingsForAUserThatNeverSavedAny() {
        assertThat(settings.findByUserId(userId)).isEmpty();
    }

    /** 재정의가 하나도 없는 설정. 없음이 {@code null}로 나오면 읽는 쪽이 매번 방어해야 한다. */
    @Test
    void readsBackAnEmptyOverrideMapRatherThanNull() {
        settings.save(new AutomationSettings(userId, AutomationMode.SEMI_AUTOMATIC, Map.of(), 0.85));

        assertThat(settings.findByUserId(userId))
                .hasValueSatisfying(
                        found -> assertThat(found.sourceOverrides()).isNotNull().isEmpty());
    }

    /**
     * 사용자가 재정의를 전부 지운 경우. 빈 맵을 "바꿀 것이 없다"로 읽으면 지운 재정의가 그대로 남아,
     * 확인받기로 되돌린 출처가 계속 자동으로 반영된다.
     */
    @Test
    void clearsEveryOverrideWhenSavedWithAnEmptyMap() {
        settings.save(new AutomationSettings(
                userId,
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(
                        InputSourceKey.of("slack"), AutomationMode.MANUAL,
                        InputSourceKey.of("gmail"), AutomationMode.MANUAL),
                0.85));

        settings.save(new AutomationSettings(userId, AutomationMode.AUTOMATIC, Map.of(), 0.85));

        assertThat(settings.findByUserId(userId)).hasValueSatisfying(found -> {
            assertThat(found.sourceOverrides()).isEmpty();
            assertThat(found.defaultMode())
                    .as("재정의를 비우는 것과 기본 모드를 바꾸는 것은 같은 저장 한 번이다")
                    .isEqualTo(AutomationMode.AUTOMATIC);
        });
    }

    /** 저장은 준 것을 얹는 것이 아니라 준 것으로 대체하는 것이다. 빠진 키는 사라져야 한다. */
    @Test
    void doesNotAccumulateOverridesAcrossSaves() {
        settings.save(new AutomationSettings(
                userId,
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.of("slack"), AutomationMode.MANUAL),
                0.85));

        settings.save(new AutomationSettings(
                userId,
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.of("gmail"), AutomationMode.AUTOMATIC),
                0.85));

        assertThat(settings.findByUserId(userId)).hasValueSatisfying(found -> assertThat(found.sourceOverrides())
                .containsExactly(Map.entry(InputSourceKey.of("gmail"), AutomationMode.AUTOMATIC)));
    }

    /** 지우는 범위는 이 사용자다. 범위가 새면 한 사람이 설정을 저장할 때마다 남의 재정의가 사라진다. */
    @Test
    void leavesOtherUsersOverridesAlone() {
        UUID otherUserId = insertUser();
        settings.save(new AutomationSettings(
                otherUserId,
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.of("slack"), AutomationMode.MANUAL),
                0.85));

        settings.save(new AutomationSettings(userId, AutomationMode.AUTOMATIC, Map.of(), 0.85));

        assertThat(settings.findByUserId(otherUserId))
                .hasValueSatisfying(found -> assertThat(found.sourceOverrides()).hasSize(1));
    }

    /** 신뢰도는 0.0 이상 1.0 이하다. 양 끝은 유효한 값이므로 왕복해도 그대로여야 한다. */
    @Test
    void acceptsBothEndsOfTheConfidenceRange() {
        UUID alwaysAsking = insertUser();
        settings.save(new AutomationSettings(userId, AutomationMode.AUTOMATIC, Map.of(), 0.0));
        settings.save(new AutomationSettings(alwaysAsking, AutomationMode.AUTOMATIC, Map.of(), 1.0));

        assertThat(settings.findByUserId(userId)).hasValueSatisfying(found -> assertThat(found.minimumConfidence())
                .isEqualTo(0.0));
        assertThat(settings.findByUserId(alwaysAsking))
                .hasValueSatisfying(
                        found -> assertThat(found.minimumConfidence()).isEqualTo(1.0));
    }

    /** V38이 넓힌 32자는 {@code integration_providers.provider_key}가 쓸 수 있는 가장 긴 키다. */
    @Test
    void acceptsASourceKeyExactlyAtTheColumnLimit() {
        InputSourceKey longest = InputSourceKey.of("a".repeat(SOURCE_KEY_LIMIT));

        settings.save(new AutomationSettings(
                userId, AutomationMode.SEMI_AUTOMATIC, Map.of(longest, AutomationMode.MANUAL), 0.85));

        assertThat(settings.findByUserId(userId))
                .hasValueSatisfying(found -> assertThat(found.sourceOverrides()).containsKey(longest));
    }

    /** 한 자만 더 길어도 저장되지 않는다. 조용히 잘려 다른 출처의 재정의가 되는 것보다 실패가 낫다. */
    @Test
    void rejectsASourceKeyPastTheColumnLimit() {
        InputSourceKey tooLong = InputSourceKey.of("a".repeat(SOURCE_KEY_LIMIT + 1));

        assertThatThrownBy(() -> settings.save(new AutomationSettings(
                        userId, AutomationMode.SEMI_AUTOMATIC, Map.of(tooLong, AutomationMode.MANUAL), 0.85)))
                .isInstanceOf(DataAccessException.class);
    }

    /** V38 이전에 대문자로 저장된 행. {@link InputSourceKey}가 정규화하므로 지금 키와 같은 자리에 놓인다. */
    @Test
    void readsAnUppercaseLeftoverRowAsTheSameKey() {
        insertSettingsRow(userId);
        insertOverrideRow(userId, "SLACK", AutomationMode.MANUAL);

        assertThat(settings.findByUserId(userId)).hasValueSatisfying(found -> assertThat(found.sourceOverrides())
                .containsExactly(Map.entry(InputSourceKey.of("slack"), AutomationMode.MANUAL)));
    }

    /**
     * 대소문자만 다른 두 행은 기본키가 {@code (user_id, source_kind)}라 함께 존재할 수 있다. 읽으면서
     * 둘이 같은 키로 접히므로, 접는 자리가 충돌을 견디지 못하면 <b>조회 자체가 죽는다</b> — 그 사용자는
     * 설정 화면도 자동화 판정도 못 하게 된다. 어느 쪽 모드가 이기는지는 정해져 있지 않지만, 하나로
     * 접혀 살아 나오는 것은 정해져 있어야 한다.
     */
    @Test
    void doesNotDieWhenBothCasingsOfTheSameKeyAreStored() {
        insertSettingsRow(userId);
        insertOverrideRow(userId, "SLACK", AutomationMode.MANUAL);
        insertOverrideRow(userId, "slack", AutomationMode.AUTOMATIC);

        assertThatCode(() -> settings.findByUserId(userId)).doesNotThrowAnyException();
        assertThat(settings.findByUserId(userId)).hasValueSatisfying(found -> assertThat(found.sourceOverrides())
                .containsOnlyKeys(InputSourceKey.of("slack")));
    }

    private void insertSettingsRow(UUID owner) {
        jdbcTemplate.update(
                "INSERT INTO automation_settings (user_id, default_mode, minimum_confidence) VALUES (?, ?, ?)",
                owner,
                AutomationMode.SEMI_AUTOMATIC.name(),
                0.85);
    }

    private void insertOverrideRow(UUID owner, String sourceKind, AutomationMode mode) {
        jdbcTemplate.update(
                "INSERT INTO automation_source_overrides (user_id, source_kind, mode) VALUES (?, ?, ?)",
                owner,
                sourceKind,
                mode.name());
    }

    /** 설정은 사용자를 참조하므로 행이 먼저 있어야 한다. 닉네임은 유일해야 해서 id에서 만든다. */
    private UUID insertUser() {
        User user = User.create("재영-" + UUID.randomUUID(), ZoneId.of("Asia/Seoul"));
        userJpaRepository.save(UserEntity.from(user));
        return user.id();
    }
}
