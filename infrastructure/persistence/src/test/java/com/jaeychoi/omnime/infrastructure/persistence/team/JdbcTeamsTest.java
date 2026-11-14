package com.jaeychoi.omnime.infrastructure.persistence.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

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
import com.jaeychoi.omnime.domain.team.RecordingTeamEvents;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamOverview;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.TeamStatus;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.InviteCode;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.RenewTeamInvite;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoredTeam;
import com.jaeychoi.omnime.domain.team.manage.TransferTeamOwnership;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 모임을 실제 Postgres에 건다. 목으로는 볼 수 없는 것 — 부분 고유 색인(모임장 하나·기다리는 신청 하나·코드 하나), 모임을 지우면
 * 따라 지워지는 표, 그리고 <b>마지막 자리에 여럿이 동시에 와도 한 명만 들어가는지</b>(모임 행 잠금)와 한 사람이 두 모임에 동시에
 * 들어가도 내 모임 수를 넘지 않는지(사용자 잠금).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcTeamsTest {

    private static final Instant NOW = Instant.parse("2026-10-03T03:00:00Z");
    private static final Duration LEAD = Duration.ofDays(3);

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
    private UUID owner;

    @BeforeEach
    void setUp() {
        teams = new JdbcTeams(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager), cipher);
        owner = user();
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    /** 자리 3개(모임장 포함)에 한 명이 이미 있고 여섯 사람이 한꺼번에 들어오면 한 명만 들어가고 다섯은 "꽉 찼어요"를 받는다. */
    @Test
    void letsOnlyOneOfManyConcurrentJoinersTakeTheLastSeat() throws Exception {
        TeamAllowances allowances = userId -> userId.equals(owner) ? new TeamAllowance(5, 3) : new TeamAllowance(5, 10);
        CreatedTeam created = create(allowances).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        JoinTeam join = new JoinTeam(
                teams, allowances, TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock);
        InviteKey key = InviteKey.token(created.invite().token());
        join.join(user(), key);
        List<UUID> joiners = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            joiners.add(user());
        }

        List<Object> results = together(joiners.stream()
                .map(joiner -> (Callable<Object>) () -> join.join(joiner, key))
                .toList());

        assertThat(results).filteredOn(JoinedTeam.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(TeamFullException.class::isInstance).hasSize(5);
        assertThat(memberCount(created.team().id())).isEqualTo(3);
    }

    /** 내 모임 수 한도가 하나 남았을 때 두 모임에 동시에 들어가도 하나만 된다 — 사용자 잠금이 줄 세운다. */
    @Test
    void keepsMyTeamLimitWhenJoiningTwoTeamsAtOnce() throws Exception {
        UUID me = user();
        TeamAllowances allowances = userId -> userId.equals(me) ? new TeamAllowance(1, 10) : new TeamAllowance(5, 10);
        CreatedTeam first = create(allowances).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        CreatedTeam second = create(allowances).create(user(), TeamFixtures.draft(JoinPolicy.APPROVAL));
        JoinTeam join = new JoinTeam(
                teams, allowances, TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock);

        List<Object> results = together(List.of(
                () -> join.join(me, InviteKey.token(first.invite().token())),
                () -> join.join(me, InviteKey.code(second.invite().code()))));

        assertThat(results).filteredOn(JoinedTeam.class::isInstance).hasSize(1);
        assertThat(results)
                .filteredOn(PlanLimitExceededException.class::isInstance)
                .hasSize(1);
        assertThat(teams.read(first.team().id()).orElseThrow().teamCountOf(me)).isEqualTo(1);
    }

    @Test
    void keepsOneOwnerPerTeamAndOnePendingRequestPerPerson() {
        UUID team = create(free())
                .create(owner, TeamFixtures.draft(JoinPolicy.APPROVAL))
                .team()
                .id();
        UUID other = user();
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'MEMBER', now())",
                team,
                other);

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE team_members SET role = 'OWNER' WHERE team_id = ? AND user_id = ?", team, other))
                .isInstanceOf(DataIntegrityViolationException.class);

        UUID applicant = user();
        insertRequest(team, applicant, "PENDING");
        insertRequest(team, applicant, "DECLINED");
        assertThatThrownBy(() -> insertRequest(team, applicant, "PENDING"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refusesASecondInviteWithTheSameCodeAndATeamWithHalfAnEnd() {
        CreatedTeam first = create(free()).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        UUID second = create(free())
                .create(owner, TeamFixtures.draft(JoinPolicy.AUTO))
                .team()
                .id();

        assertThatThrownBy(() -> jdbc.update(
                        """
                        UPDATE team_invites SET code_hash = (SELECT code_hash FROM team_invites WHERE team_id = ?)
                         WHERE team_id = ?
                        """,
                        first.team().id(),
                        second))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE teams SET ends_at = now() WHERE id = ?", second))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void transfersOwnershipWithoutBreakingTheSingleOwnerIndex() {
        CreatedTeam created = create(free()).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        UUID member = user();
        new JoinTeam(teams, free(), TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock)
                .join(member, InviteKey.token(created.invite().token()));

        new TransferTeamOwnership(teams, TeamEvents.NONE, TeamIntegrations.NONE, clock)
                .transfer(owner, created.team().id(), member);

        TeamState state = teams.read(created.team().id()).orElseThrow();
        assertThat(state.ownerId()).isEqualTo(member);
        assertThat(state.members()).extracting(TeamMember::role).containsExactly(TeamRole.OWNER, TeamRole.MEMBER);
    }

    @Test
    void aTeamRowCannotBeDeletedUnderItsMembersInviteRequestsAndDenials() {
        UUID team = create(free())
                .create(owner, TeamFixtures.draft(JoinPolicy.APPROVAL))
                .team()
                .id();
        UUID applicant = user();
        insertRequest(team, applicant, "PENDING");
        jdbc.update(
                "INSERT INTO team_invite_denials (team_id, user_id, generation, reason, created_at) VALUES (?, ?, 1, 'KICKED', now())",
                team,
                user());

        // 모임은 지우지 않는다(지움 표시, 재설계 PR-D) — 딸린 줄이 있으면 모임 행은 지워지지 않는다(전에는 CASCADE로 함께 사라졌다).
        assertThatThrownBy(() -> jdbc.update("DELETE FROM teams WHERE id = ?", team))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        for (String table : List.of("team_members", "team_invites", "team_join_requests", "team_invite_denials")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE team_id = ?", Integer.class, team))
                    .as(table)
                    .isOne();
        }
    }

    /** 이름·토큰·코드는 원문으로 남지 않고, 모임장에게는 풀어서 다시 보여 준다. 새 초대는 같은 행에서 회차를 올린다. */
    @Test
    void keepsNoPlainTextButShowsTheInviteBackAndRenewsItInPlace() {
        CreatedTeam created = create(free()).create(owner, TeamFixtures.draft("비밀 모임", JoinPolicy.AUTO));
        UUID team = created.team().id();

        String stored = jdbc.queryForObject(
                """
                SELECT encode(t.name_enc, 'escape') || encode(i.token_hash, 'hex') || encode(i.token_enc, 'escape')
                       || encode(i.code_hash, 'hex') || encode(i.code_enc, 'escape')
                  FROM teams t JOIN team_invites i ON i.team_id = t.id WHERE t.id = ?
                """,
                String.class,
                team);
        assertThat(stored)
                .doesNotContain(created.invite().token(), created.invite().code(), "비밀 모임");
        TeamState state = teams.read(team).orElseThrow();
        assertThat(state.team()).isEqualTo(created.team());
        assertThat(state.revealInvite()).contains(created.invite());

        IssuedTeamInvite renewed = new RenewTeamInvite(teams, free(), TeamFixtures.DIGEST, clock)
                .renew(owner, team)
                .issued();

        assertThat(renewed.invite().generation()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM team_invites WHERE team_id = ?", Integer.class, team))
                .isEqualTo(1);
        assertThat(teams.findInviteByCodeDigest(
                        TeamFixtures.DIGEST.of(new InviteCode(created.invite().code()))))
                .isEmpty();
        assertThat(new JoinTeam(
                                teams,
                                free(),
                                TeamFixtures.DIGEST,
                                new InMemoryInviteCodeAttempts(10),
                                TeamEvents.NONE,
                                clock)
                        .join(user(), InviteKey.code(renewed.code()))
                        .outcome())
                .isEqualTo(JoinOutcome.JOINED);
    }

    /**
     * 내 모임 수는 삭제 대기와 끝난 모임에 남긴 신청을 세지 않는다. 되살릴 때는 모임장과 멤버을 모두 잠그고, 그 사이 한도가 찬 멤버은
     * 빼고 되살린다.
     */
    @Test
    void countsByTheRulesAndRestoresWithoutMembersWhoReachedTheirLimit() {
        UUID member = user();
        TeamAllowances allowances =
                userId -> userId.equals(member) ? new TeamAllowance(1, 10) : new TeamAllowance(5, 10);
        CreatedTeam created = create(allowances).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        UUID team = created.team().id();
        JoinTeam join = new JoinTeam(
                teams, allowances, TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock);
        join.join(member, InviteKey.token(created.invite().token()));
        Team deleted = new DeleteTeam(teams, TeamSchedules.NONE, TeamEvents.NONE, clock).delete(owner, team);
        assertThat(deleted.status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(teams.read(team).orElseThrow().teamCountOf(member)).isZero();

        CreatedTeam elsewhere = create(allowances).create(user(), TeamFixtures.draft(JoinPolicy.APPROVAL));
        join.join(member, InviteKey.token(elsewhere.invite().token()));
        assertThat(teams.read(team).orElseThrow().teamCountOf(member)).isEqualTo(1);

        RestoredTeam restored = new RestoreTeam(
                        teams, allowances, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, clock)
                .restore(owner, team);

        assertThat(restored.team().status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(restored.excludedMemberIds()).containsExactly(member);
        assertThat(teams.read(team).orElseThrow().members())
                .extracting(TeamMember::userId)
                .containsExactly(owner);
        assertThat(teams.read(team).orElseThrow().team()).isEqualTo(restored.team());

        jdbc.update(
                "UPDATE teams SET status = 'ARCHIVED', archived_at = now() WHERE id = ?",
                elsewhere.team().id());
        assertThat(teams.read(team).orElseThrow().teamCountOf(member)).isZero();
    }

    /** 내 모임 목록은 멤버 줄이 있는 모임 전부(상태 무관)이고, 내 신청 목록은 기다리는 것만이다. */
    @Test
    void listsTheTeamsIAmInAndTheRequestsIAmWaitingOn() {
        UUID member = user();
        CreatedTeam open = create(free()).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        CreatedTeam approval = create(free()).create(owner, TeamFixtures.draft(JoinPolicy.APPROVAL));
        JoinTeam join = new JoinTeam(
                teams, free(), TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock);
        join.join(member, InviteKey.token(open.invite().token()));
        JoinedTeam requested =
                join.join(member, InviteKey.token(approval.invite().token()));
        insertRequest(open.team().id(), user(), "DECLINED");

        assertThat(teams.teamsOf(member))
                .extracting(state -> state.team().id())
                .containsExactly(open.team().id());
        assertThat(teams.teamsOf(owner))
                .extracting(state -> state.team().id())
                .containsExactlyInAnyOrder(open.team().id(), approval.team().id());
        assertThat(teams.pendingRequestsBy(member)).singleElement().satisfies(request -> assertThat(request.id())
                .isEqualTo(requested.requestId()));
        assertThat(teams.teamCountOf(member)).isEqualTo(2);
    }

    /** 여러 모임의 모습(모임·모임장·멤버 수)을 한 번에 읽고, 없는 모임은 빠진다. */
    @Test
    void readsOverviewsOfSeveralTeamsAtOnceAndSkipsMissingOnes() {
        UUID member = user();
        CreatedTeam open = create(free()).create(owner, TeamFixtures.draft(JoinPolicy.AUTO));
        UUID otherOwner = user();
        CreatedTeam quiet = create(free()).create(otherOwner, TeamFixtures.draft(JoinPolicy.APPROVAL));
        new JoinTeam(teams, free(), TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), TeamEvents.NONE, clock)
                .join(member, InviteKey.token(open.invite().token()));

        assertThat(teams.overviewsOf(List.of(open.team().id(), quiet.team().id(), UUID.randomUUID())))
                .extracting(
                        overview -> overview.team().id(),
                        overview -> overview.team().name(),
                        TeamOverview::ownerId,
                        TeamOverview::memberCount)
                .containsExactlyInAnyOrder(
                        tuple(open.team().id(), open.team().name(), owner, 2),
                        tuple(quiet.team().id(), quiet.team().name(), otherOwner, 1));
        assertThat(teams.overviewsOf(List.of())).isEmpty();
    }

    /**
     * 곧 끝남 알림은 끝나는 날마다 한 번 집히고(행의 표식), 끝나는 날을 바꾸면 다시 집힌다. 찾기는 한 회차 몫만 준다.
     */
    @Test
    void findsTeamsToNoticeOncePerEndDateAndAgainAfterTheEndDateMoves() {
        UUID first = endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(10));
        UUID second = endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(11));
        endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(30));
        Instant now = NOW.plus(Duration.ofDays(8));
        RecordingTeamEvents events = new RecordingTeamEvents();
        AdvanceTeamLifecycle lifecycle = lifecycle(events, now);

        assertThat(teams.endingNoticeDue(now, LEAD, 1)).containsExactly(first);
        assertThat(teams.endingNoticeDue(now, LEAD, 10)).containsExactly(first, second);
        assertThat(lifecycle.noticeEnding(10)).isEqualTo(2);
        assertThat(teams.endingNoticeDue(now, LEAD, 10)).isEmpty();
        assertThat(lifecycle.noticeEnding(10)).isZero();
        assertThat(events.events()).containsExactly("ending:" + owner, "ending:" + owner);

        jdbc.update("UPDATE teams SET ends_at = ends_at + interval '1 hour' WHERE id = ?", first);

        assertThat(teams.endingNoticeDue(now, LEAD, 10)).containsExactly(first);
        assertThat(teams.endingNoticeDue(NOW.plus(Duration.ofDays(12)), LEAD, 10))
                .as("끝나는 날이 지난 모임은 알림이 아니라 끝내기 대상이다")
                .isEmpty();
    }

    /** 끝나는 날: 보관은 끝남, 삭제는 삭제 대기(기다리던 신청은 거절). 7일 뒤 완전 삭제는 행과 딸린 표를 함께 지운다. */
    @Test
    void endsArchivesOrSchedulesDeletionAndThenPurgesWithEverythingAttached() {
        UUID archive = endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(10));
        UUID delete = endingTeam(EndPolicy.DELETE, Duration.ofDays(10));
        UUID later = endingTeam(EndPolicy.DELETE, Duration.ofDays(20));
        UUID applicant = user();
        insertRequest(archive, applicant, "PENDING");
        insertRequest(delete, applicant, "PENDING");
        jdbc.update(
                "INSERT INTO team_invite_denials (team_id, user_id, generation, reason, created_at) VALUES (?, ?, 1, 'KICKED', now())",
                delete,
                user());
        Instant ended = NOW.plus(Duration.ofDays(10));

        assertThat(teams.endDue(ended, 10)).containsExactly(archive, delete);
        assertThat(lifecycle(TeamEvents.NONE, ended).endDue(10)).isEqualTo(2);

        assertThat(teams.read(archive).orElseThrow().team().status()).isEqualTo(TeamStatus.ARCHIVED);
        Team pending = teams.read(delete).orElseThrow().team();
        assertThat(pending.status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(pending.purgeAt()).isEqualTo(ended.plus(Duration.ofDays(7)));
        assertThat(jdbc.queryForList(
                        "SELECT status FROM team_join_requests WHERE user_id = ? AND decided_by IS NULL",
                        String.class,
                        applicant))
                .containsExactly("DECLINED", "DECLINED");
        assertThat(teams.endDue(ended, 10)).isEmpty();
        assertThat(teams.read(later).orElseThrow().team().status()).isEqualTo(TeamStatus.ACTIVE);

        Instant purge = pending.purgeAt();
        assertThat(teams.purgeDue(purge.minusSeconds(1), 10)).isEmpty();
        assertThat(teams.purgeDue(purge, 10)).containsExactly(delete);
        assertThat(lifecycle(TeamEvents.NONE, purge).purgeDue(10)).isEqualTo(1);

        assertThat(teams.read(delete)).isEmpty();
        // 정리는 지움 표시다(재설계 PR-D) — 행과 딸린 줄은 남고, 이름·설명·사진과 초대 해시가 빈다.
        assertThat(jdbc.queryForMap(
                        "SELECT deleted_at IS NOT NULL AS deleted, name_enc IS NULL AS nameless FROM teams WHERE id = ?",
                        delete))
                .containsEntry("deleted", true)
                .containsEntry("nameless", true);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM team_invites WHERE team_id = ? AND token_hash IS NULL AND code_hash IS NULL"
                                + " AND revoked_at IS NOT NULL",
                        Integer.class,
                        delete))
                .isOne();
        for (String table : List.of("team_members", "team_join_requests", "team_invite_denials")) {
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM " + table + " WHERE team_id = ?", Integer.class, delete))
                    .as(table)
                    .isPositive();
        }
        assertThat(teams.purgeDue(purge.plusSeconds(60), 10)).as("한 번만 정리한다").isEmpty();
        assertThat(teams.read(archive)).as("끝난 모임은 지우지 않는다").isPresent();
    }

    /**
     * 정기 작업의 모임 잠금은 남이 잡은 행을 기다리지 않고 건너뛴다({@code SKIP LOCKED}) — 회차 잠금 없이 여러 대가 함께 돌아도 같은 모임에
     * 줄 서지 않는다. 놓이면 다음 회차가 집는다. 숨긴 모임은 완전 삭제 정리만 잡는다.
     */
    @Test
    void schedulerLocksSkipATeamSomeoneElseHoldsInsteadOfWaiting() throws Exception {
        UUID team = endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(10));
        Instant now = NOW.plus(Duration.ofDays(8));
        RecordingTeamEvents events = new RecordingTeamEvents();

        Instant started = Instant.now();
        holdingTeamRow(team, () -> {
            assertThat(teams.lockedIfFree(team, locked -> true)).isEmpty();
            assertThat(teams.lockedIfFreeEvenIfHidden(team, locked -> true)).isEmpty();
            assertThat(lifecycle(events, now).noticeEnding(10)).isZero();
        });
        assertThat(Duration.between(started, Instant.now()))
                .as("기다리지 않는다 — 잡은 쪽은 10초까지 쥐고 있다")
                .isLessThan(Duration.ofSeconds(5));
        assertThat(events.events()).isEmpty();

        assertThat(lifecycle(events, now).noticeEnding(10)).isOne();
        assertThat(events.events()).containsExactly("ending:" + owner);

        jdbc.update("UPDATE teams SET moderated_hidden_at = now() WHERE id = ?", team);
        assertThat(teams.lockedIfFree(team, locked -> true)).isEmpty();
        assertThat(teams.lockedIfFreeEvenIfHidden(team, locked -> true)).contains(true);
    }

    /** 여러 대가 같은 회차를 한꺼번에 돌아도 모임마다 곧 끝남 알림은 한 번이고, 빠지는 모임도 없다. */
    @Test
    void noticesEachTeamOnceWhenManyInstancesRunTogether() throws Exception {
        List<UUID> ending = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            ending.add(endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(10).plusMinutes(index)));
        }
        Instant now = NOW.plus(Duration.ofDays(8));
        RecordingTeamEvents events = new RecordingTeamEvents();
        List<Callable<Object>> instances = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            instances.add(() -> lifecycle(events, now).noticeEnding(10));
        }

        List<Object> noticed = together(instances);

        assertThat(noticed).allSatisfy(result -> assertThat(result).isInstanceOf(Integer.class));
        assertThat(noticed.stream().mapToInt(Integer.class::cast).sum()).isEqualTo(ending.size());
        assertThat(events.events()).hasSize(ending.size());
        assertThat(teams.endingNoticeDue(now, LEAD, 10)).isEmpty();
    }

    /** 다른 트랜잭션에서 모임 행을 쥔 채로 {@code work}를 돌린다. 끝나면 놓는다. */
    private void holdingTeamRow(UUID team, Runnable work) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        ExecutorService holder = Executors.newSingleThreadExecutor();
        try {
            Future<?> holding =
                    holder.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                        jdbc.queryForList("SELECT id FROM teams WHERE id = ? FOR UPDATE", team);
                        held.countDown();
                        try {
                            done.await(10, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                        }
                    }));
            held.await();
            try {
                work.run();
            } finally {
                done.countDown();
                holding.get();
            }
        } finally {
            holder.shutdown();
        }
    }

    private UUID endingTeam(EndPolicy policy, Duration after) {
        return create(free())
                .create(
                        owner,
                        new TeamDraft(
                                "제주 여행", null, null, "#FF8A00", null, JoinPolicy.APPROVAL, NOW.plus(after), policy))
                .team()
                .id();
    }

    private AdvanceTeamLifecycle lifecycle(TeamEvents events, Instant now) {
        return new AdvanceTeamLifecycle(
                teams, TeamSchedules.NONE, events, TeamIntegrations.NONE, LEAD, Clock.fixed(now, ZoneOffset.UTC));
    }

    private CreateTeam create(TeamAllowances allowances) {
        return new CreateTeam(teams, allowances, TeamFixtures.DIGEST, clock);
    }

    private static TeamAllowances free() {
        return userId -> new TeamAllowance(5, 10);
    }

    private void insertRequest(UUID team, UUID userId, String status) {
        jdbc.update(
                """
                INSERT INTO team_join_requests (id, team_id, user_id, invite_generation, status, created_at, decided_at)
                VALUES (?, ?, ?, 1, ?, now(), CASE WHEN ? = 'PENDING' THEN NULL ELSE now() END)
                """,
                UUID.randomUUID(),
                team,
                userId,
                status,
                status);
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
