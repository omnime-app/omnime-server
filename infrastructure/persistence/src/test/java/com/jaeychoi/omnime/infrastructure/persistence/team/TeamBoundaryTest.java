package com.jaeychoi.omnime.infrastructure.persistence.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 모임의 경계값을 실제 Postgres에서 본다. 인메모리 대역이 같은 규칙으로 센다고 적혀 있어도 SQL이 4와 5, 9와 10에서 같은 쪽으로
 * 갈리는지는 여기서만 확인된다 — 마지막 한 자리에 둘이 동시에 오는 경우도.
 *
 * <p>그리고 CHECK 제약이 그 가장자리에서 맞는 것을 받고 틀린 것을 거절하는지 본다. 제약은 코드가 실수했을 때 마지막으로 막는 자리다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamBoundaryTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Duration LEAD = Duration.ofDays(3);
    private static final TeamAllowances FREE = userId -> new TeamAllowance(5, 10);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final List<UUID> users = new ArrayList<>();
    private JdbcTeams teams;
    private CreateTeam create;
    private JoinTeam join;

    @BeforeEach
    void setUp() {
        teams = new JdbcTeams(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager), cipher);
        create = new CreateTeam(teams, FREE, TeamFixtures.DIGEST, clock);
        join = new JoinTeam(
                teams, FREE, TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock);
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    // ---- 내 모임 수 4 / 5 ----

    /** 진행 3 + 끝남 1 = 4, 삭제 대기 1은 세지 않는다. 그래서 다섯 번째를 만들 수 있고, 그 뒤로는 SQL이 5를 센다. */
    @Test
    void countsArchivedButNotPendingDeleteSoTheFifthIsOpenAtFourAndClosedAtFive() {
        UUID me = user();
        for (int i = 0; i < 3; i++) {
            create.create(me, TeamFixtures.draft(JoinPolicy.AUTO));
        }
        UUID archived =
                create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)).team().id();
        jdbc.update("UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?", archived);
        UUID deleted =
                create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)).team().id();
        new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, clock).delete(me, deleted);

        assertThat(teams.teamCountOf(me)).isEqualTo(4);

        create.create(me, TeamFixtures.draft(JoinPolicy.AUTO));

        assertThat(teams.teamCountOf(me)).isEqualTo(5);
        assertTeamLimit(() -> create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)));
        CreatedTeam open = create.create(user(), TeamFixtures.draft(JoinPolicy.AUTO));
        assertTeamLimit(() -> join.join(me, InviteKey.token(open.invite().token())));
    }

    /** 진행 4 + 진행 중인 모임에 남긴 신청 1 = 5. 신청한 모임이 끝남이 되면 그 신청은 세지 않아 다시 4다(고정). */
    @Test
    void countsAPendingRequestOnlyWhileItsTeamIsActive() {
        UUID me = user();
        for (int i = 0; i < 4; i++) {
            create.create(me, TeamFixtures.draft(JoinPolicy.AUTO));
        }
        CreatedTeam applied = create.create(user(), TeamFixtures.draft(JoinPolicy.APPROVAL));

        assertThat(join.join(me, InviteKey.token(applied.invite().token())).outcome())
                .isEqualTo(JoinOutcome.REQUESTED);
        assertThat(teams.teamCountOf(me)).isEqualTo(5);
        assertTeamLimit(() -> create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)));

        jdbc.update(
                "UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?",
                applied.team().id());

        assertThat(teams.teamCountOf(me)).isEqualTo(4);
    }

    // ---- 멤버 수 9 / 10 ----

    @Test
    void letsTheTenthMemberInAtNineAndRefusesTheEleventh() {
        CreatedTeam team = teamWithMembers(9);

        assertThat(join.join(user(), InviteKey.token(team.invite().token())).outcome())
                .isEqualTo(JoinOutcome.JOINED);
        assertThat(memberCount(team.team().id())).isEqualTo(10);
        assertThatThrownBy(() -> join.join(user(), InviteKey.token(team.invite().token())))
                .isInstanceOf(TeamFullException.class);
        assertThat(memberCount(team.team().id())).isEqualTo(10);
    }

    /** 9명인 모임의 마지막 자리에 둘이 동시에 오면 정확히 한 명만 들어간다. */
    @Test
    void letsExactlyOneOfTwoConcurrentJoinersTakeTheTenthSeat() throws Exception {
        CreatedTeam team = teamWithMembers(9);
        InviteKey key = InviteKey.token(team.invite().token());
        UUID first = user();
        UUID second = user();

        List<Object> results = together(List.of(() -> join.join(first, key), () -> join.join(second, key)));

        assertThat(results).filteredOn(JoinedTeam.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(TeamFullException.class::isInstance).hasSize(1);
        assertThat(memberCount(team.team().id())).isEqualTo(10);
    }

    /** 내 모임이 4개인 사람이 두 모임에 동시에 들어가면 하나만 된다. */
    @Test
    void letsAUserAtFourJoinOnlyOneOfTwoTeamsAtOnce() throws Exception {
        UUID me = user();
        for (int i = 0; i < 4; i++) {
            create.create(me, TeamFixtures.draft(JoinPolicy.AUTO));
        }
        CreatedTeam open = create.create(user(), TeamFixtures.draft(JoinPolicy.AUTO));
        CreatedTeam approval = create.create(user(), TeamFixtures.draft(JoinPolicy.APPROVAL));

        List<Object> results = together(List.of(
                () -> join.join(me, InviteKey.token(open.invite().token())),
                () -> join.join(me, InviteKey.token(approval.invite().token()))));

        assertThat(results).filteredOn(JoinedTeam.class::isInstance).hasSize(1);
        assertThat(results)
                .filteredOn(PlanLimitExceededException.class::isInstance)
                .hasSize(1);
        assertThat(teams.teamCountOf(me)).isEqualTo(5);
    }

    /** 4개인 사람이 만들기와 들어가기를 동시에 해도 하나만 된다 — 둘 다 같은 사용자 잠금을 지난다. */
    @Test
    void letsAUserAtFourEitherCreateOrJoinButNotBothAtOnce() throws Exception {
        UUID me = user();
        for (int i = 0; i < 4; i++) {
            create.create(me, TeamFixtures.draft(JoinPolicy.AUTO));
        }
        CreatedTeam open = create.create(user(), TeamFixtures.draft(JoinPolicy.AUTO));

        List<Object> results = together(List.of(
                () -> create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)),
                () -> join.join(me, InviteKey.token(open.invite().token()))));

        assertThat(results)
                .filteredOn(PlanLimitExceededException.class::isInstance)
                .hasSize(1);
        assertThat(teams.teamCountOf(me)).isEqualTo(5);
    }

    /** 취소한 신청은 부분 고유 색인에 걸리지 않는다 — 같은 모임에 다시 신청할 수 있다. */
    @Test
    void letsAnApplicantApplyAgainAfterCancellingUnderThePendingOnlyUniqueIndex() {
        UUID me = user();
        CreatedTeam approval = create.create(user(), TeamFixtures.draft(JoinPolicy.APPROVAL));
        InviteKey key = InviteKey.token(approval.invite().token());
        UUID first = join.join(me, key).requestId();
        new CancelJoinRequest(teams, clock).cancel(me, first);

        JoinedTeam again = join.join(me, key);

        assertThat(again.outcome()).isEqualTo(JoinOutcome.REQUESTED);
        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_join_requests WHERE user_id = ? ORDER BY created_at, id",
                        String.class,
                        me))
                .containsExactlyInAnyOrder("CANCELED", "PENDING");
    }

    // ---- 정기 작업이 찾는 SQL의 가장자리 ----

    /** 알림 찾기는 {@code ends_at − 3일 ≤ now < ends_at}이다. 1마이크로초(Postgres의 가장 작은 단위) 차이로 갈린다. */
    @Test
    void findsTheEndingNoticeFromExactlyThreeDaysBeforeUntilJustBeforeTheEnd() {
        UUID team = endingTeam(Duration.ofDays(10));
        Instant endsAt = NOW.plus(Duration.ofDays(10));

        assertThat(teams.endingNoticeDue(endsAt.minus(LEAD).minusNanos(1_000), LEAD, 10))
                .isEmpty();
        assertThat(teams.endingNoticeDue(endsAt.minus(LEAD), LEAD, 10)).containsExactly(team);
        assertThat(teams.endingNoticeDue(endsAt.minusNanos(1_000), LEAD, 10)).containsExactly(team);
        assertThat(teams.endingNoticeDue(endsAt, LEAD, 10)).isEmpty();
    }

    @Test
    void findsTheEndAtExactlyTheEndInstantAndNotOneMillisecondBefore() {
        UUID team = endingTeam(Duration.ofDays(10));
        Instant endsAt = NOW.plus(Duration.ofDays(10));

        assertThat(teams.endDue(endsAt.minusMillis(1), 10)).isEmpty();
        assertThat(teams.endDue(endsAt, 10)).containsExactly(team);
    }

    @Test
    void findsThePurgeAtExactlyThePurgeInstantAndNotOneMillisecondBefore() {
        UUID me = user();
        UUID team =
                create.create(me, TeamFixtures.draft(JoinPolicy.AUTO)).team().id();
        new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, clock).delete(me, team);
        Instant purgeAt = NOW.plus(Duration.ofDays(7));

        assertThat(teams.purgeDue(purgeAt.minusMillis(1), 10)).isEmpty();
        assertThat(teams.purgeDue(purgeAt, 10)).containsExactly(team);
    }

    // ---- CHECK 제약 ----

    @Test
    void requiresTheEndDateAndTheEndPolicyTogether() {
        assertThatCode(() -> insertTeam("ACTIVE", NOW, "ARCHIVE", null, null)).doesNotThrowAnyException();
        assertThatCode(() -> insertTeam("ACTIVE", null, null, null, null)).doesNotThrowAnyException();

        assertThatThrownBy(() -> insertTeam("ACTIVE", NOW, null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTeam("ACTIVE", null, "DELETE", null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 삭제 대기 ⇔ 삭제 요청 시각. 완전 삭제할 시각은 칸이 아니라 요청 + 7일로 셈한다(재설계 PR-D, purge_at을 지웠다). 묘비(이미 지운 모임을 옮긴 줄)만
     * 지움 표시와 함께 요청 시각을 모른다.
     */
    @Test
    void requiresAPendingDeleteTeamToCarryItsRequestInstant() {
        assertThatCode(() -> insertTeam("PENDING_DELETE", null, null, NOW, null))
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> insertTeam("PENDING_DELETE", null, null, null, null))
                .as("삭제 대기인데 삭제 요청 시각이 없다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTeam("ACTIVE", null, null, NOW, null))
                .as("진행 중인데 삭제 요청 시각이 있다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertTeam("ARCHIVED", NOW, NOW, null))
                .as("끝났는데 삭제 요청 시각이 있다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatCode(() -> jdbc.update(
                        "INSERT INTO teams (id, status, created_at, updated_at, deleted_at)"
                                + " VALUES (?, 'PENDING_DELETE', now(), now(), now())",
                        UUID.randomUUID()))
                .as("묘비 — 이름·색·요청 시각 없이 지움 표시만")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO teams (id, status, created_at, updated_at) VALUES (?, 'PENDING_DELETE', now(), now())",
                        UUID.randomUUID()))
                .as("지우지 않은 모임은 이름·색이 있다")
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO teams (id, name_enc, color, status, created_at, updated_at, deleted_at)"
                                + " VALUES (?, '\\x01'::bytea, '#FF8A00', 'ACTIVE', now(), now(), now())",
                        UUID.randomUUID()))
                .as("지운 모임은 삭제 대기를 거쳤다")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /**
     * 끝남이면 끝난 시각이 있어야 한다 — 되살리기가 이것으로 돌아갈 상태를 가른다. 반대로 끝남에서 삭제 대기로 간 모임은 되살릴 때를
     * 위해 끝난 시각을 들고 있어도 된다.
     */
    @Test
    void requiresAnArchivedTeamToCarryItsArchivedInstantButLetsAPendingDeleteOneKeepIt() {
        assertThatCode(() -> insertTeam("ARCHIVED", NOW, null, null)).doesNotThrowAnyException();
        assertThatCode(() -> insertTeam("PENDING_DELETE", NOW, NOW, NOW.plus(Duration.ofDays(7))))
                .as("끝남에서 삭제 대기로 간 모임")
                .doesNotThrowAnyException();
        assertThatCode(() -> insertTeam("PENDING_DELETE", null, NOW, NOW.plus(Duration.ofDays(7))))
                .as("진행에서 삭제 대기로 간 모임")
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> insertTeam("ARCHIVED", null, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void startsJoinRequestAndDenialGenerationsAtOne() {
        UUID team = insertTeam("ACTIVE", null, null, null, null);

        assertThatCode(() -> insertRequest(team, 1)).doesNotThrowAnyException();
        assertThatCode(() -> insertDenial(team, 1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> insertRequest(team, 0)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insertDenial(team, 0)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void requiresADecisionInstantExactlyWhenARequestIsNoLongerPending() {
        UUID team = insertTeam("ACTIVE", null, null, null, null);

        assertThatCode(() -> insertRequest(team, "PENDING", null)).doesNotThrowAnyException();
        assertThatCode(() -> insertRequest(team, "DECLINED", NOW))
                .as("작업이 닫은 신청은 정한 사람이 없어도 된다")
                .doesNotThrowAnyException();

        assertThatThrownBy(() -> insertRequest(team, "PENDING", NOW))
                .isInstanceOf(DataIntegrityViolationException.class);
        for (String decided : List.of("ACCEPTED", "DECLINED", "CANCELED")) {
            assertThatThrownBy(() -> insertRequest(team, decided, null))
                    .as(decided)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void startsInviteGenerationsAtOne() {
        UUID atOne = insertTeam("ACTIVE", null, null, null, null);
        UUID atZero = insertTeam("ACTIVE", null, null, null, null);

        assertThatCode(() -> insertInvite(atOne, 1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> insertInvite(atZero, 0)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // ---- 도우미 ----

    /** 모임장을 포함해 {@code members}명인 바로 들어오기 모임. */
    private CreatedTeam teamWithMembers(int members) {
        CreatedTeam team = create.create(user(), TeamFixtures.draft(JoinPolicy.AUTO));
        for (int i = 1; i < members; i++) {
            join.join(user(), InviteKey.token(team.invite().token()));
        }
        assertThat(memberCount(team.team().id())).isEqualTo(members);
        return team;
    }

    private UUID endingTeam(Duration after) {
        return create.create(
                        user(),
                        new TeamDraft(
                                "제주 여행",
                                null,
                                null,
                                "#FF8A00",
                                null,
                                JoinPolicy.AUTO,
                                NOW.plus(after),
                                EndPolicy.ARCHIVE))
                .team()
                .id();
    }

    private UUID insertTeam(
            String status, Instant endsAt, String endPolicy, Instant deleteRequestedAt, Instant purgeAt) {
        return insertTeam(status, endsAt, endPolicy, null, deleteRequestedAt, purgeAt);
    }

    private UUID insertTeam(String status, Instant archivedAt, Instant deleteRequestedAt, Instant purgeAt) {
        return insertTeam(status, null, null, archivedAt, deleteRequestedAt, purgeAt);
    }

    private UUID insertTeam(
            String status,
            Instant endsAt,
            String endPolicy,
            Instant archivedAt,
            Instant deleteRequestedAt,
            Instant purgeAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO teams (id, name_enc, color, ends_at, end_policy, status, archived_at, delete_requested_at,
                                   created_at, updated_at)
                VALUES (?, ?, '#FF8A00', ?, ?, ?, ?, ?, now(), now())
                """,
                id,
                new byte[] {1},
                timestamp(endsAt),
                endPolicy,
                status,
                timestamp(archivedAt),
                timestamp(deleteRequestedAt));
        return id;
    }

    private void insertRequest(UUID team, int generation) {
        jdbc.update(
                """
                INSERT INTO team_join_requests (id, team_id, user_id, invite_generation, status, created_at)
                VALUES (?, ?, ?, ?, 'PENDING', now())
                """,
                UUID.randomUUID(),
                team,
                user(),
                generation);
    }

    private void insertDenial(UUID team, int generation) {
        jdbc.update(
                """
                INSERT INTO team_invite_denials (team_id, user_id, generation, reason, created_at)
                VALUES (?, ?, ?, 'KICKED', now())
                """,
                team,
                user(),
                generation);
    }

    private void insertRequest(UUID team, String status, Instant decidedAt) {
        jdbc.update(
                """
                INSERT INTO team_join_requests (id, team_id, user_id, invite_generation, status, created_at, decided_at)
                VALUES (?, ?, ?, 1, ?, now(), ?)
                """,
                UUID.randomUUID(),
                team,
                user(),
                status,
                timestamp(decidedAt));
    }

    private void insertInvite(UUID team, int generation) {
        jdbc.update(
                """
                INSERT INTO team_invites (team_id, generation, token_hash, token_enc, code_hash, code_enc,
                                          issued_by, issued_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now(), now() + interval '7 days')
                """,
                team,
                generation,
                UUID.randomUUID().toString().getBytes(),
                new byte[] {1},
                UUID.randomUUID().toString().getBytes(),
                new byte[] {1},
                user());
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private int memberCount(UUID teamId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM team_members WHERE team_id = ?", Integer.class, teamId);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사람-" + id);
        users.add(id);
        return id;
    }

    private static void assertTeamLimit(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(PlanLimitExceededException.class, failure -> assertThat(failure.limit())
                        .isEqualTo(PlanLimit.TEAM_LIMIT));
    }

    /** 모두 준비된 뒤 한꺼번에 출발시킨다. 던진 예외는 결과로 돌려준다. */
    private static List<Object> together(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (RuntimeException failure) {
                        return failure;
                    }
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<Object> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
