package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserRepository;
import com.jaeychoi.omnime.domain.user.auth.model.SocialIdentity;
import com.jaeychoi.omnime.domain.user.auth.model.SocialProvider;
import com.jaeychoi.omnime.domain.user.auth.model.VerifiedIdentity;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 탈퇴 유예가 끝난 계정의 익명화를 실제 스키마에 건다. 여러 모듈의 표를 SQL로 직접 고치므로, 표·칸 이름이
 * 틀리거나 CASCADE가 남기기로 한 기록을 함께 지우는지는 Postgres에서만 드러난다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class WithdrawnUserAnonymizerBoundaryTest {

    private static final Instant WITHDRAWN_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant ANONYMIZED_AT = Instant.parse("2026-02-01T00:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private UserJpaRepository userJpaRepository;

    @Autowired
    private SocialIdentityJpaRepository socialIdentityJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private UserRepository users;
    private JdbcWithdrawnUserAnonymizer anonymizer;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        users = new JpaUserRepository(userJpaRepository, socialIdentityJpaRepository, transactions);
        anonymizer = new JdbcWithdrawnUserAnonymizer(jdbc, transactions);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM users");
    }

    @Test
    void removesTheAccountDetailsAndKeepsTheRecords() {
        UUID userId = seedWithdrawnUserWithEverything();

        boolean anonymized = anonymizer.anonymize(userId, ANONYMIZED_AT);

        assertThat(anonymized).isTrue();
        assertThat(count("SELECT count(*) FROM social_identities WHERE user_id = ?", userId))
                .isZero();
        assertThat(count("SELECT count(*) FROM notification_settings WHERE user_id = ?", userId))
                .isZero();
        assertThat(count("SELECT count(*) FROM automation_settings WHERE user_id = ?", userId))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, userId))
                .startsWith("withdrawn-")
                .doesNotContain("탈퇴할사람");
        assertThat(jdbc.queryForObject(
                        "SELECT anonymized_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId))
                .isTrue();

        assertThat(jdbc.queryForObject(
                        "SELECT email FROM integration_connections WHERE user_id = ?", String.class, userId))
                .isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT external_account_id FROM integration_connections WHERE user_id = ?",
                        String.class,
                        userId))
                .startsWith("withdrawn-");
        assertThat(jdbc.queryForObject(
                        "SELECT access_token_enc FROM integration_connections WHERE user_id = ?", byte[].class, userId))
                .as("토큰을 폐기한다 — 칸을 비운다")
                .isNull();
        assertThat(count(
                        "SELECT count(*) FROM integration_received_messages WHERE connection_id IN "
                                + "(SELECT id FROM integration_connections WHERE user_id = ?)",
                        userId))
                .as("연동 행을 지우면 CASCADE로 메시지까지 사라진다. 메시지는 남기기로 했다")
                .isEqualTo(1);
    }

    @Test
    void anonymizesOnlyOnce() {
        UUID userId = seedWithdrawnUserWithEverything();
        anonymizer.anonymize(userId, ANONYMIZED_AT);

        assertThat(anonymizer.anonymize(userId, ANONYMIZED_AT.plusSeconds(60))).isFalse();
    }

    @Test
    void leavesAnActiveAccountAlone() {
        User user = register("살아있는사람", "kakao-sub-active");

        assertThat(anonymizer.anonymize(user.id(), ANONYMIZED_AT)).isFalse();
        assertThat(users.findBySocial(SocialProvider.KAKAO, "kakao-sub-active")).isPresent();
    }

    @Test
    void anAnonymizedAccountCannotBeRestored() {
        UUID userId = seedWithdrawnUserWithEverything();
        anonymizer.anonymize(userId, ANONYMIZED_AT);

        assertThat(users.restore(userId, ANONYMIZED_AT)).isFalse();
        assertThat(users.findWithdrawnById(userId)).isEmpty();
    }

    private UUID seedWithdrawnUserWithEverything() {
        User user = register("탈퇴할사람", "kakao-sub-withdrawn");
        UUID userId = user.id();
        jdbc.update("INSERT INTO notification_settings (user_id) VALUES (?)", userId);
        jdbc.update(
                "INSERT INTO automation_settings (user_id, default_mode, minimum_confidence) VALUES (?, 'MANUAL', 0.85)",
                userId);
        UUID connectionId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO integration_connections
                    (id, user_id, team_id, provider_key, external_account_id, email, status,
                     access_token_enc, connected_at)
                VALUES (?, ?, gen_random_uuid(), 'webex', 'webex-account-1', 'someone@example.com', 'CONNECTED',
                        '\\x01'::bytea, NOW())
                """,
                connectionId,
                userId);
        jdbc.update(
                """
                INSERT INTO integration_received_messages
                    (id, connection_id, external_room_id, external_message_id, body_enc, occurred_at, received_at)
                VALUES (?, ?, 'room-1', 'message-1', '\\x01'::bytea, NOW(), NOW())
                """,
                UUID.randomUUID(),
                connectionId);
        users.softDeleteById(userId, WITHDRAWN_AT);
        return userId;
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(
                user,
                SocialIdentity.of(
                        user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, "someone@example.com", true)));
    }

    private int count(String sql, UUID userId) {
        Integer counted = jdbc.queryForObject(sql, Integer.class, userId);
        return counted == null ? 0 : counted;
    }
}
