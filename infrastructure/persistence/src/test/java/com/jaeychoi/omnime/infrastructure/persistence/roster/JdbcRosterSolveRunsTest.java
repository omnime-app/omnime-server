package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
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

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCharacter;
import com.jaeychoi.omnime.domain.roster.solve.CandidateScores;
import com.jaeychoi.omnime.domain.roster.solve.ConflictCondition;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.RunTrigger;
import com.jaeychoi.omnime.domain.roster.solve.SlotShortage;
import com.jaeychoi.omnime.domain.roster.solve.SolveConflict;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOptions;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.solve.SolveRelax;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.UuidV7;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 계산·대안을 실제 Postgres에 건다 — 왕복(jsonb 덩어리까지), 집기는 한 번, 취소된 계산은 끝을 적지 못함, 같은 지문의 재사용, 스윕의 고르기,
 * 게시하면 고르지 않은 대안이 지워지고 그 계산은 다시 쓰지 않음, 계산이 있는 근무표는 마감 정기 작업이 다시 고르지 않음.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcRosterSolveRunsTest {

    private static final Instant NOW = Instant.parse("2026-11-26T03:00:00Z");
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);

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

    private final List<UUID> users = new ArrayList<>();
    private JdbcRosters rosters;
    private JdbcRosterSolveRuns runs;
    private UUID minji;
    private Roster roster;

    @BeforeEach
    void setUp() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        rosters = new JdbcRosters(named, new TransactionTemplate(transactionManager), cipher);
        runs = new JdbcRosterSolveRuns(named);
        UUID owner = user();
        minji = user();
        UUID teamId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                teamId,
                cipher.seal("카페팀"));
        roster = Roster.create(
                teamId,
                owner,
                "12월 근무표",
                DEC_1,
                LocalDate.of(2026, 12, 31),
                RosterMode.REQUESTS,
                NOW.minusSeconds(3600),
                RosterFixtures.cafe(),
                null,
                new RosterLimits(20, 1240, 62),
                RosterDetails.none(),
                ZoneId.of("Asia/Seoul"),
                NOW.minusSeconds(86_400));
        rosters.insert(
                roster,
                List.of(new RosterMember(minji, List.of(RosterFixtures.BARISTA), null, MemberJoin.START)),
                List.of());
        rosters.locked(roster.id(), locked -> {
            locked.updateStatus(RosterStatus.REQUESTING, NOW);
            return null;
        });
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM teams");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void roundTripsARunAndItsCandidates() {
        RosterSolveRun queued =
                RosterSolveRun.queued(roster.id(), SolveKind.FULL, options(null), RunTrigger.OWNER, minji, null, NOW);
        runs.insert(queued);
        assertThat(runs.find(queued.id())).contains(queued);
        assertThat(runs.latest(roster.id(), java.util.Set.of(SolveKind.FULL))).contains(queued);
        assertThat(runs.any(roster.id())).isTrue();
        assertThat(rosters.requestsClosingBy(NOW, null, 10))
                .as("계산이 있는 근무표는 다시 닫지 않는다")
                .isEmpty();

        RosterSolveRun claimed =
                runs.claim(queued.id(), NOW.plusSeconds(30), NOW).orElseThrow();
        assertThat(claimed.status()).isEqualTo(RunStatus.RUNNING);
        assertThat(claimed.attempts()).isEqualTo(1);
        assertThat(runs.claim(queued.id(), NOW.plusSeconds(30), NOW))
                .as("집기는 한 번")
                .isEmpty();
        assertThat(runs.extendLease(queued.id(), NOW.plusSeconds(60))).isTrue();

        CandidateCell cell = new CandidateCell(minji, DEC_1, RosterFixtures.OPEN, RosterFixtures.BARISTA);
        RosterCandidate candidate = RosterCandidate.of(
                UuidV7.generate(),
                queued.id(),
                roster.id(),
                1,
                CandidateCharacter.BALANCED,
                new CandidateScores(91, 2, 1, 3, 0),
                List.of(cell),
                NOW);
        SolveConflict conflict = new SolveConflict(
                List.of(new ConflictCondition("MONTHLY_MAX_NIGHTS", 14, "한 달 최대 야간 14일")), "아래 조건을 함께 지키면 …");
        RosterSolveRun done =
                claimed.done(SolveOutcome.FOUND, "hash", conflict, List.of(), null, 1234, NOW.plusSeconds(5));
        assertThat(runs.finish(done)).isTrue();
        runs.insertCandidates(List.of(candidate));

        RosterSolveRun read = runs.find(queued.id()).orElseThrow();
        assertThat(read.status()).isEqualTo(RunStatus.DONE);
        assertThat(read.conflict()).isEqualTo(conflict);
        assertThat(read.elapsedMs()).isEqualTo(1234);
        assertThat(runs.candidates(queued.id())).containsExactly(candidate);
        assertThat(runs.reusable(roster.id(), SolveKind.FULL, "hash", 0, UUID.randomUUID()))
                .contains(read);
        assertThat(runs.reusable(roster.id(), SolveKind.FULL, "hash", 1, UUID.randomUUID()))
                .isEmpty();

        List<RosterAssignment> previous = List.of(new RosterAssignment(
                minji, DEC_1, RosterFixtures.OPEN, RosterFixtures.BARISTA, AssignmentOrigin.MANUAL, true, false));
        runs.markApplied(candidate.id(), previous, "after", NOW);
        RosterCandidate applied = runs.candidate(candidate.id()).orElseThrow();
        assertThat(applied.previous()).isEqualTo(previous);
        assertThat(runs.markUndone(candidate.id(), NOW)).isTrue();
        assertThat(runs.markUndone(candidate.id(), NOW)).as("한 번만").isFalse();
    }

    @Test
    void aCancelledRunCannotFinishAndShortagesAndRelaxRoundTrip() {
        RosterSolveRun first =
                RosterSolveRun.queued(roster.id(), SolveKind.FULL, options(null), RunTrigger.OWNER, minji, null, NOW);
        runs.insert(first);
        RosterSolveRun claimed =
                runs.claim(first.id(), NOW.plusSeconds(30), NOW).orElseThrow();
        assertThat(runs.cancelActive(roster.id(), NOW)).isEqualTo(1);
        assertThat(runs.extendLease(first.id(), NOW.plusSeconds(60))).isFalse();
        assertThat(runs.finish(claimed.done(SolveOutcome.FOUND, "h", null, List.of(), null, 1, NOW)))
                .isFalse();

        RosterSolveRun whatIf = RosterSolveRun.queued(
                roster.id(),
                SolveKind.WHAT_IF,
                options(new SolveRelax(ConditionType.MONTHLY_MAX_NIGHTS, 16)),
                RunTrigger.OWNER,
                minji,
                null,
                NOW);
        runs.insert(whatIf);
        assertThat(runs.find(whatIf.id()).orElseThrow().options().relax())
                .isEqualTo(new SolveRelax(ConditionType.MONTHLY_MAX_NIGHTS, 16));
        assertThat(runs.latest(roster.id(), java.util.Set.of(SolveKind.FULL)))
                .as("WHAT_IF는 최근 계산이 아니다")
                .contains(runs.find(first.id()).orElseThrow());

        RosterSolveRun shortage = RosterSolveRun.shortage(
                roster.id(),
                options(null),
                RunTrigger.REQUESTS_CLOSED,
                null,
                List.of(new SlotShortage(DEC_1, RosterFixtures.OPEN, RosterFixtures.BARISTA, 1, 0, List.of(minji))),
                NOW.plusSeconds(1));
        runs.insert(shortage);
        assertThat(runs.find(shortage.id())).contains(shortage);

        RosterSolveRun afterAsk = RosterSolveRun.queued(
                roster.id(), SolveKind.FULL, options(null), RunTrigger.ASK_ACCEPTED, null, null, NOW);
        runs.insert(afterAsk);
        assertThat(runs.find(afterAsk.id()).orElseThrow().trigger()).isEqualTo(RunTrigger.ASK_ACCEPTED);
    }

    @Test
    void theSweepFindsStaleQueuedAndExpiredRunningRuns() {
        RosterSolveRun queued =
                RosterSolveRun.queued(roster.id(), SolveKind.FULL, options(null), RunTrigger.OWNER, minji, null, NOW);
        runs.insert(queued);
        assertThat(runs.staleQueued(NOW.plusSeconds(1), 10)).containsExactly(queued.id());
        assertThat(runs.touchQueued(queued.id(), NOW.plusSeconds(5))).isTrue();
        assertThat(runs.staleQueued(NOW.plusSeconds(1), 10)).isEmpty();

        runs.claim(queued.id(), NOW.plusSeconds(30), NOW);
        assertThat(runs.expiredRunning(NOW.plusSeconds(10), 10)).isEmpty();
        assertThat(runs.requeue(queued.id(), NOW.plusSeconds(10)))
                .as("임차가 남았으면 되살리지 않는다")
                .isFalse();
        assertThat(runs.expiredRunning(NOW.plusSeconds(31), 10))
                .extracting(RosterSolveRun::id)
                .containsExactly(queued.id());
        assertThat(runs.requeue(queued.id(), NOW.plusSeconds(31))).isTrue();
        assertThat(runs.find(queued.id()).orElseThrow().status()).isEqualTo(RunStatus.QUEUED);
        assertThat(runs.fail(queued.id(), "실패", NOW.plusSeconds(32))).isTrue();
        assertThat(runs.find(queued.id()).orElseThrow().failure()).isEqualTo("실패");
    }

    @Test
    void publishingDeletesTheCandidatesThatWereNotChosenAndStopsReusingTheirRun() {
        RosterSolveRun run =
                RosterSolveRun.queued(roster.id(), SolveKind.FULL, options(null), RunTrigger.OWNER, minji, null, NOW);
        runs.insert(run);
        RosterSolveRun claimed = runs.claim(run.id(), NOW.plusSeconds(30), NOW).orElseThrow();
        assertThat(runs.finish(claimed.done(SolveOutcome.FOUND, "pruned", null, List.of(), null, 1, NOW)))
                .isTrue();
        RosterSolveRun intact =
                RosterSolveRun.queued(roster.id(), SolveKind.FULL, options(null), RunTrigger.OWNER, minji, null, NOW);
        runs.insert(intact);
        RosterSolveRun intactClaimed =
                runs.claim(intact.id(), NOW.plusSeconds(30), NOW).orElseThrow();
        runs.finish(intactClaimed.done(SolveOutcome.FOUND, "intact", null, List.of(), null, 1, NOW));
        CandidateCell cell = new CandidateCell(minji, DEC_1, RosterFixtures.OPEN, RosterFixtures.BARISTA);
        RosterCandidate chosen = RosterCandidate.of(
                UuidV7.generate(),
                run.id(),
                roster.id(),
                1,
                CandidateCharacter.BALANCED,
                new CandidateScores(100, 0, 0, 1, 0),
                List.of(cell),
                NOW);
        RosterCandidate other = RosterCandidate.of(
                UuidV7.generate(),
                run.id(),
                roster.id(),
                2,
                CandidateCharacter.MOST_REQUESTS,
                new CandidateScores(100, 0, 0, 1, 0),
                List.of(cell),
                NOW);
        runs.insertCandidates(List.of(chosen, other));
        runs.markChosen(chosen.id(), NOW);

        rosters.locked(roster.id(), locked -> {
            locked.publish(1, ZoneId.of("Asia/Seoul"), Map.of(), List.of(), NOW);
            return null;
        });

        assertThat(runs.candidate(chosen.id())).isPresent();
        assertThat(runs.candidate(other.id())).isEmpty();
        assertThat(runs.reusable(roster.id(), SolveKind.FULL, "pruned", 0, UUID.randomUUID()))
                .as("대안을 잃은 계산은 옮기면 대안이 모자란다")
                .isEmpty();
        assertThat(runs.reusable(roster.id(), SolveKind.FULL, "intact", 0, UUID.randomUUID()))
                .as("대안을 잃지 않은 계산은 그대로 다시 쓴다")
                .map(RosterSolveRun::id)
                .contains(intact.id());
    }

    private static SolveOptions options(SolveRelax relax) {
        return new SolveOptions(true, false, relax, 0, 10);
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사람-" + id);
        users.add(id);
        return id;
    }
}
