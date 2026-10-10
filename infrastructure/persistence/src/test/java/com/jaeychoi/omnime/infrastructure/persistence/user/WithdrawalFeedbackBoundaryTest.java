package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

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
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalFeedback;
import com.jaeychoi.omnime.domain.user.withdrawal.WithdrawalReason;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 탈퇴 사유 줄의 일생을 실제 스키마에 건다 — 표시와 함께 남고, 복구하면 시각이 적히고, 익명화·파기 때 사람과의 끈만 끊긴다. 가입 후
 * 일수를 SQL이 세므로 Postgres에서만 맞는지 보인다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class WithdrawalFeedbackBoundaryTest {

    private static final Instant SIGNED_UP_AT = Instant.parse("2026-01-01T09:00:00Z");
    private static final Instant WITHDRAWN_AT = Instant.parse("2026-01-11T08:59:59Z");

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
    private JdbcWithdrawnUserPurger purger;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        users = new JpaUserRepository(userJpaRepository, socialIdentityJpaRepository, transactions);
        anonymizer = new JdbcWithdrawnUserAnonymizer(jdbc, transactions);
        purger = new JdbcWithdrawnUserPurger(jdbc);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM withdrawal_feedback");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void leavesTheFeedbackBesideTheMarkWithWholeDaysSinceSignup() {
        User user = register("떠나는사람", "kakao-sub-1");

        users.softDeleteById(user.id(), WITHDRAWN_AT, WithdrawalFeedback.of(WithdrawalReason.OTHER, "알림이 너무 많아요"));

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(jdbc.queryForMap("SELECT user_id, reason, detail, days_since_signup, withdrawn_at, restored_at"
                        + " FROM withdrawal_feedback"))
                .containsEntry("user_id", user.id())
                .containsEntry("reason", "OTHER")
                .containsEntry("detail", "알림이 너무 많아요")
                .as("9일 23시간 59분 59초는 꽉 찬 9일이다")
                .containsEntry("days_since_signup", 9)
                .containsEntry("restored_at", null);
    }

    @Test
    void anAlreadyWithdrawnAccountGetsNoSecondRow() {
        User user = register("떠나는사람", "kakao-sub-1");
        users.softDeleteById(user.id(), WITHDRAWN_AT, WithdrawalFeedback.of(WithdrawalReason.NOT_USING, null));

        users.softDeleteById(
                user.id(), WITHDRAWN_AT.plusSeconds(60), WithdrawalFeedback.of(WithdrawalReason.INCONVENIENT, null));

        assertThat(count("SELECT count(*) FROM withdrawal_feedback")).isEqualTo(1);
    }

    @Test
    void withdrawingWithoutFeedbackLeavesNoRow() {
        User user = register("떠나는사람", "kakao-sub-1");

        users.softDeleteById(user.id(), WITHDRAWN_AT);

        assertThat(count("SELECT count(*) FROM withdrawal_feedback")).isZero();
    }

    @Test
    void restoringStampsOnlyThisWithdrawalsRowAndKeepsIt() {
        User user = register("돌아온사람", "kakao-sub-1");
        Instant firstRestore = WITHDRAWN_AT.plusSeconds(3600);
        users.softDeleteById(user.id(), WITHDRAWN_AT, WithdrawalFeedback.of(WithdrawalReason.NOT_USING, null));
        users.restore(user.id(), firstRestore);
        Instant again = WITHDRAWN_AT.plusSeconds(86400);
        users.softDeleteById(user.id(), again, WithdrawalFeedback.of(WithdrawalReason.SWITCHING_APP, null));

        assertThat(users.restore(user.id(), again.plusSeconds(60))).isTrue();

        assertThat(jdbc.queryForObject(
                        "SELECT restored_at FROM withdrawal_feedback WHERE reason = 'NOT_USING'", OffsetDateTime.class))
                .as("앞선 탈퇴의 복구 시각은 그대로다")
                .isEqualTo(firstRestore.atOffset(ZoneOffset.UTC));
        assertThat(jdbc.queryForObject(
                        "SELECT restored_at FROM withdrawal_feedback WHERE reason = 'SWITCHING_APP'",
                        OffsetDateTime.class))
                .isEqualTo(again.plusSeconds(60).atOffset(ZoneOffset.UTC));
    }

    @Test
    void anonymizingCutsTheTieToThePersonAndKeepsTheRest() {
        User user = register("떠나는사람", "kakao-sub-1");
        users.softDeleteById(user.id(), WITHDRAWN_AT, WithdrawalFeedback.of(WithdrawalReason.OTHER, "알림이 너무 많아요"));

        anonymizer.anonymize(user.id(), WITHDRAWN_AT.plusSeconds(86400L * 31));

        assertThat(jdbc.queryForMap("SELECT user_id, reason, detail, days_since_signup FROM withdrawal_feedback"))
                .containsEntry("user_id", null)
                .containsEntry("reason", "OTHER")
                .containsEntry("detail", "알림이 너무 많아요")
                .containsEntry("days_since_signup", 9);
    }

    /** 익명화를 건너뛴 계정이 파기돼도 줄은 남고 사람과의 끈만 끊긴다(외래 키의 ON DELETE SET NULL). */
    @Test
    void purgingKeepsTheRowWithoutThePerson() {
        User user = register("떠나는사람", "kakao-sub-1");
        users.softDeleteById(user.id(), WITHDRAWN_AT, WithdrawalFeedback.of(WithdrawalReason.MISSING_FEATURE, null));

        assertThat(purger.purge(user.id(), WITHDRAWN_AT.plusSeconds(1))).isTrue();

        assertThat(jdbc.queryForMap("SELECT user_id, reason FROM withdrawal_feedback"))
                .containsEntry("user_id", null)
                .containsEntry("reason", "MISSING_FEATURE");
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        User registered = users.register(
                user, SocialIdentity.of(user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, null, false)));
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?", SIGNED_UP_AT.atOffset(ZoneOffset.UTC), user.id());
        return registered;
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
