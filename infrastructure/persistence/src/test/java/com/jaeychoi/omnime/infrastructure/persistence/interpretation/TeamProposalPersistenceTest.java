package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalTeam;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 모임 제안은 interpretations 한 줄을 멤버 모두가 함께 본다(2026-10-05 연동 모임 서버 설계 2·9절). 실제 스키마 위에서 고정하는 것 —
 * 개인 조회가 모임 제안을 돌려주지 않는 것, 잠그고 한 번만 처리하는 것, 모임이 지워지면 함께 지워지는 것, 새 일정만 들어가는 것.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamProposalPersistenceTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-10-10T09:00:00+09:00");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleProposalJpaRepository proposalJpaRepository;

    @Autowired
    private InterpretationAssetJpaRepository sourceAssetJpaRepository;

    @Autowired
    private InterpretationTargetCandidateJpaRepository targetCandidateJpaRepository;

    @Autowired
    private InterpretationTargetJpaRepository targetJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private ScheduleProposalRepository proposals;
    private TransactionTemplate transactions;
    private UUID connectorId;
    private UUID memberId;
    private UUID teamId;

    @BeforeEach
    void setUp() {
        proposals = new JpaScheduleProposalRepository(
                proposalJpaRepository, sourceAssetJpaRepository, targetCandidateJpaRepository, targetJpaRepository);
        transactions = new TransactionTemplate(transactionManager);
        connectorId = insertUser();
        memberId = insertUser();
        teamId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at)"
                        + " VALUES (?, decode('00', 'hex'), '#FF8A00', NOW(), NOW())",
                teamId);
    }

    @Test
    void keepsTheTeamAndTheSourceCopyOnTheRow() {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));

        assertThat(proposals.findPendingByTeamIds(List.of(teamId)))
                .singleElement()
                .satisfies(found -> {
                    assertThat(found.id()).isEqualTo(saved.id());
                    assertThat(found.team()).isEqualTo(ProposalTeam.of(teamId, "slack", "C1", "general"));
                    assertThat(found.userId()).isEqualTo(connectorId);
                });
    }

    /**
     * AI 대화에서 고른 모임의 설정은 제안 줄에 봉인돼 남고 그대로 읽힌다 — 못 맞춘 이름은 사용자가 말한 것이라 평문으로 남지 않는다.
     */
    @Test
    void keepsTheAskedTeamSettingsSealedOnTheRow() {
        UUID invited = UUID.randomUUID();
        AskedTeamSettings settings = new AskedTeamSettings("TODO", false, List.of(invited), List.of("철수"), true, true);
        ScheduleProposal saved = proposals.save(ScheduleProposal.pending(
                        memberId,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.9,
                        false,
                        "회비",
                        List.of(),
                        new ScheduleDraft(
                                "회비", START_AT, null, null, null, null, null, null, null, null, null, null, null, null,
                                null),
                        InterpretationTrace.unknown())
                .forTeam(ProposalTeam.asked(teamId, settings)));

        assertThat(proposals.findByUserIdAndStatus(memberId, ProposalStatus.PENDING))
                .singleElement()
                .satisfies(found -> {
                    assertThat(found.id()).isEqualTo(saved.id());
                    assertThat(found.team().asked()).isTrue();
                    assertThat(found.team().settings()).isEqualTo(settings);
                });
        byte[] sealed = jdbc.queryForObject(
                "SELECT asked_team_settings_enc FROM interpretations WHERE id = ?", byte[].class, saved.id());
        assertThat(new String(sealed, java.nio.charset.StandardCharsets.UTF_8)).doesNotContain("철수");
    }

    /** 모임 제안의 user_id는 연동한 모임장이다. 개인 조회에 잡히면 모임장이 개인 경로로 모임 제안을 처리할 수 있다. */
    @Test
    void personalQueriesNeverSeeTeamProposals() {
        ScheduleProposal team = proposals.save(teamProposal("회의"));

        assertThat(proposals.findByIdAndUserId(team.id(), connectorId)).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(connectorId, ProposalStatus.PENDING))
                .isEmpty();
        assertThat(proposals.findGroupMembers(connectorId, List.of(team.id()))).isEmpty();
        assertThat(proposals.compareAndSetStatus(
                        team.id(), connectorId, ProposalStatus.PENDING, ProposalStatus.ACCEPTED))
                .isFalse();
        assertThat(proposals.acceptEdited(team.id(), connectorId)).isFalse();
        assertThat(proposals.markDismissed(team.id(), connectorId, UUID.randomUUID()))
                .isFalse();
    }

    @Test
    void resolvesATeamProposalOnceAndRecordsWhoDidIt() {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));

        boolean first = transactions.execute(
                status -> proposals.lockTeamProposal(saved.id(), teamId).isPresent()
                        && proposals.resolveTeamProposal(saved.id(), teamId, ProposalStatus.ACCEPTED, memberId));
        boolean second = proposals.resolveTeamProposal(saved.id(), teamId, ProposalStatus.REJECTED, connectorId);

        assertThat(first).isTrue();
        assertThat(second).as("이미 처리된 제안").isFalse();
        assertThat(jdbc.queryForObject("SELECT resolved_by FROM interpretations WHERE id = ?", UUID.class, saved.id()))
                .isEqualTo(memberId);
        assertThat(proposals.findPendingByTeamIds(List.of(teamId))).isEmpty();
    }

    /** 경로의 모임과 제안의 모임이 다르면 잠그지 못한다. */
    @Test
    void locksOnlyWithinItsTeam() {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));

        java.util.Optional<ScheduleProposal> locked =
                transactions.execute(status -> proposals.lockTeamProposal(saved.id(), UUID.randomUUID()));

        assertThat(locked).isEmpty();
    }

    /**
     * 두 멤버가 동시에 처리하면 뒤의 사람이 잠금에서 기다렸다가 앞사람이 커밋한 상태를 읽는다 — 하나만 이긴다.
     */
    @Test
    void twoMembersHandlingAtOnceLetOnlyOneWin() throws Exception {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));
        int racers = 4;
        ExecutorService pool = Executors.newFixedThreadPool(racers);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < racers; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return transactions.execute(status -> proposals
                            .lockTeamProposal(saved.id(), teamId)
                            .filter(locked -> locked.status() == ProposalStatus.PENDING)
                            .map(locked -> proposals.resolveTeamProposal(
                                    saved.id(), teamId, ProposalStatus.ACCEPTED, memberId))
                            .orElse(false));
                }));
            }
            start.countDown();
            long winners = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    winners++;
                }
            }
            assertThat(winners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 모임이 완전 삭제되면 모임 제안도 함께 지운다. */
    @Test
    void keepsTeamProposalsBecauseTheTeamIsNeverDeleted() {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));

        // 모임은 지움 표시로 남는다(재설계 PR-D) — 제안이 가리키는 동안 모임 행은 지워지지 않는다(전에는 CASCADE로 제안도 사라졌다).
        assertThatThrownBy(() -> jdbc.update("DELETE FROM teams WHERE id = ?", teamId))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM interpretations WHERE id = ?", Integer.class, saved.id()))
                .isOne();
    }

    /** 모임 연동은 새 일정만 만든다(제안 P1). 스키마가 막는다. */
    @Test
    void refusesAChangeProposalForATeam() {
        ScheduleProposal saved = proposals.save(teamProposal("회의"));

        assertThatThrownBy(() -> jdbc.update("UPDATE interpretations SET type = 'CANCEL' WHERE id = ?", saved.id()))
                .hasMessageContaining("ck_interpretations_team_create");
    }

    private ScheduleProposal teamProposal(String title) {
        return ScheduleProposal.pending(
                        connectorId,
                        null,
                        ProposalType.CREATE,
                        null,
                        null,
                        null,
                        0.9,
                        false,
                        title,
                        List.of(),
                        new ScheduleDraft(
                                title, START_AT, null, null, null, null, null, null, null, null, null, null, null, null,
                                null),
                        InterpretationTrace.unknown())
                .forTeam(ProposalTeam.of(teamId, "slack", "C1", "general"));
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "멤버-" + id);
        return id;
    }
}
