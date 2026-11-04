package com.jaeychoi.omnime.infrastructure.persistence.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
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
 * 보관 기간이 끝난 탈퇴 계정의 파기를 실제 스키마에 건다. 계정에 매달린 기록이 한 문장으로 사라지는지는
 * CASCADE가 빠짐없이 걸려 있어야 하는 일이라 Postgres에서만 드러난다 — 하나라도 빠지면 FK가 삭제를 막는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class WithdrawnUserPurgerBoundaryTest {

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
        jdbc.update("DELETE FROM users");
    }

    @Test
    void removesTheAccountWithEverythingHangingOffIt() {
        UUID userId = seedAnonymizedUserWithRecords();

        boolean purged = purger.purge(userId, WITHDRAWN_AT.plusSeconds(1));

        assertThat(purged).isTrue();
        assertThat(count("SELECT count(*) FROM users WHERE id = ?", userId)).isZero();
        assertThat(count("SELECT count(*) FROM integration_connections WHERE user_id = ?", userId))
                .isZero();
        assertThat(count("SELECT count(*) FROM assets WHERE user_id = ?", userId))
                .isZero();
        assertThat(count("SELECT count(*) FROM integration_received_messages WHERE body_enc IS NOT NULL"))
                .as("받은 메시지는 연동 행에 매달려 있다. 계정을 지우면 함께 사라져야 한다")
                .isZero();
    }

    /**
     * 근무표 임시 멤버 서버 1 — 근무 멤버는 회원 줄(roster_member_accounts)로만 사용자에 이어진다. 파기는 그 회원의 근무 멤버를 지워 신청(칸과
     * 같은 외래 키 길)까지 함께 사라지게 하고, 같은 근무표의 임시 멤버는 남긴다.
     */
    @Test
    void removesTheirRosterMembersWithWhatHangsOffThemButKeepsGuests() {
        UUID userId = seedAnonymizedUserWithRecords();
        UUID rosterId = seedRoster(userId);
        UUID mine = UUID.randomUUID();
        UUID guest = UUID.randomUUID();
        rosterMember(rosterId, mine);
        jdbc.update(
                "INSERT INTO roster_member_accounts (roster_id, member_id, user_id) VALUES (?, ?, ?)",
                rosterId,
                mine,
                userId);
        rosterMember(rosterId, guest);
        jdbc.update(
                "INSERT INTO roster_member_guests (roster_id, member_id, name) VALUES (?, ?, '유진')", rosterId, guest);
        for (UUID member : List.of(mine, guest)) {
            jdbc.update(
                    "INSERT INTO roster_requests (roster_id, member_id, submitted_at) VALUES (?, ?, NOW())",
                    rosterId,
                    member);
        }

        assertThat(purger.purge(userId, WITHDRAWN_AT.plusSeconds(1))).isTrue();

        assertThat(count("SELECT count(*) FROM roster_members WHERE member_id = ?", mine))
                .isZero();
        assertThat(count("SELECT count(*) FROM roster_requests WHERE member_id = ?", mine))
                .as("근무 멤버를 지우면 신청이 외래 키를 따라 함께 사라진다(칸도 같은 길)")
                .isZero();
        assertThat(count("SELECT count(*) FROM roster_member_guests WHERE member_id = ?", guest))
                .as("임시 멤버는 회원과 이어져 있지 않다")
                .isOne();
        assertThat(count("SELECT count(*) FROM roster_requests WHERE member_id = ?", guest))
                .isOne();
    }

    @Test
    void leavesAnAccountWithdrawnAfterTheCutoff() {
        UUID userId = seedAnonymizedUserWithRecords();

        assertThat(purger.purge(userId, WITHDRAWN_AT)).isFalse();
        assertThat(count("SELECT count(*) FROM users WHERE id = ?", userId)).isEqualTo(1);
    }

    @Test
    void leavesAnActiveAccountAlone() {
        User user = register("살아있는사람", "kakao-sub-active");

        assertThat(purger.purge(user.id(), WITHDRAWN_AT.plusSeconds(1))).isFalse();
        assertThat(users.findById(user.id())).isPresent();
    }

    /** 익명화를 기다리는 계정만 보는 조회와 달리, 파기 대상은 익명화된 계정까지 포함한다. */
    @Test
    void findsAnonymizedAccountsForThePurge() {
        UUID userId = seedAnonymizedUserWithRecords();

        assertThat(users.findWithdrawnBefore(WITHDRAWN_AT.plusSeconds(1), 10)).doesNotContain(userId);
        assertThat(users.findAllWithdrawnBefore(WITHDRAWN_AT.plusSeconds(1), 10))
                .containsExactly(userId);
    }

    private UUID seedAnonymizedUserWithRecords() {
        User user = register("탈퇴할사람", "kakao-sub-withdrawn");
        UUID userId = user.id();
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
        jdbc.update(
                "INSERT INTO assets (id, user_id, type, object_key, mime_type) VALUES (?, ?, 'IMAGE', ?, 'image/jpeg')",
                UUID.randomUUID(),
                userId,
                userId + "/screenshot.jpg");
        users.softDeleteById(userId, WITHDRAWN_AT);
        anonymizer.anonymize(userId, ANONYMIZED_AT);
        return userId;
    }

    /** 근무표 하나(모임 포함) — 근무 멤버를 매달 자리. */
    private UUID seedRoster(UUID createdBy) {
        UUID teamId = UUID.randomUUID();
        UUID rosterId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, '\\x01'::bytea, '#FF8A00', NOW(),"
                        + " NOW())",
                teamId);
        jdbc.update(
                """
                INSERT INTO rosters (id, team_id, title_enc, start_date, end_date, mode, status, holiday_mode, swap_enabled,
                                     swap_owner_approval, swap_lock_hours, created_by, created_at, updated_at)
                VALUES (?, ?, '\\x01'::bytea, DATE '2026-12-01', DATE '2026-12-31', 'DIRECT', 'EDITING', 'WEEKEND', TRUE,
                        TRUE, 24, ?, NOW(), NOW())
                """,
                rosterId,
                teamId,
                createdBy);
        return rosterId;
    }

    private void rosterMember(UUID rosterId, UUID memberId) {
        jdbc.update(
                "INSERT INTO roster_members (roster_id, member_id, joined, added_at) VALUES (?, ?, 'START', NOW())",
                rosterId,
                memberId);
    }

    private User register(String nickname, String subject) {
        User user = User.create(nickname, ZoneId.of("Asia/Seoul"));
        return users.register(
                user,
                SocialIdentity.of(
                        user.id(), new VerifiedIdentity(SocialProvider.KAKAO, subject, "someone@example.com", true)));
    }

    private int count(String sql, Object... args) {
        Integer counted = jdbc.queryForObject(sql, Integer.class, args);
        return counted == null ? 0 : counted;
    }
}
