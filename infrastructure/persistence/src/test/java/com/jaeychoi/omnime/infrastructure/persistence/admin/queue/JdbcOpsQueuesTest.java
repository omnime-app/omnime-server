package com.jaeychoi.omnime.infrastructure.persistence.admin.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.queue.FailedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.FailureReasonCount;
import com.jaeychoi.omnime.domain.admin.queue.InterpretationQueueStatus;
import com.jaeychoi.omnime.domain.admin.queue.QueuedInterpretationJob;
import com.jaeychoi.omnime.domain.admin.queue.QueuedMarketingPush;
import com.jaeychoi.omnime.domain.admin.queue.QueuedRosterSolveRun;
import com.jaeychoi.omnime.domain.admin.queue.QueuedSupportCase;
import com.jaeychoi.omnime.domain.admin.queue.RosterQueueStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 큐 목록 — 열린 것만 오래된 차례로, 끝난 것·기간 밖은 빠지고, 멈춤·기한 지남·오래 쥠은 기준 시각으로 가른다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcOpsQueuesTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcOpsQueues queues;
    private UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM interpretation_jobs");
        jdbc.update("DELETE FROM roster_solve_runs");
        jdbc.update("DELETE FROM support_cases");
        jdbc.update("DELETE FROM marketing_push_recipients");
        jdbc.update("DELETE FROM marketing_push_campaigns");
        queues = new JdbcOpsQueues(new NamedParameterJdbcTemplate(jdbc));
        userId = user();
    }

    @Test
    void interpretationJobsAreTheWaitingAndRunningOnesOldestFirst() {
        UUID running = job("RUNNING", NOW.minusSeconds(1_800), NOW.minusSeconds(1_200), null, null);
        UUID pending = job("PENDING", NOW.minusSeconds(60), null, null, null);
        UUID fresh = job("RUNNING", NOW.minusSeconds(30), NOW.minusSeconds(20), null, null);
        job("DONE", NOW.minusSeconds(3_600), NOW.minusSeconds(3_500), NOW.minusSeconds(3_400), null);

        List<QueuedInterpretationJob> rows =
                queues.interpretationJobs(EnumSet.allOf(InterpretationQueueStatus.class), NOW.minusSeconds(600), 50);

        assertThat(rows).extracting(QueuedInterpretationJob::id).containsExactly(running, pending, fresh);
        assertThat(rows).extracting(QueuedInterpretationJob::stuck).containsExactly(true, false, false);
        assertThat(rows.getFirst().userId()).isEqualTo(userId);
        assertThat(rows.getFirst().inputSource()).isEqualTo("TEXT");
        assertThat(queues.interpretationJobs(EnumSet.of(InterpretationQueueStatus.PENDING), NOW, 50))
                .extracting(QueuedInterpretationJob::id)
                .containsExactly(pending);
        assertThat(queues.interpretationJobs(EnumSet.allOf(InterpretationQueueStatus.class), NOW, 2))
                .hasSize(2);
    }

    @Test
    void failuresAreCountedByReasonWithinTheWindowAndListedNewestFirst() {
        UUID older = job(
                "FAILED", NOW.minusSeconds(7_300), NOW.minusSeconds(7_250), NOW.minusSeconds(7_200), "PROVIDER_FAILED");
        UUID newer = job(
                "FAILED", NOW.minusSeconds(3_700), NOW.minusSeconds(3_650), NOW.minusSeconds(3_600), "PROVIDER_FAILED");
        UUID noSchedule = job(
                "NO_SCHEDULE",
                NOW.minusSeconds(1_900),
                NOW.minusSeconds(1_850),
                NOW.minusSeconds(1_800),
                "NOT_SCHEDULE_TALK");
        job("FAILED", NOW.minusSeconds(200_000), NOW.minusSeconds(199_000), NOW.minusSeconds(198_000), "TIMED_OUT");
        job("DONE", NOW.minusSeconds(100), NOW.minusSeconds(90), NOW.minusSeconds(80), null);
        Instant since = NOW.minusSeconds(86_400);

        assertThat(queues.failureReasons(since))
                .containsExactly(
                        new FailureReasonCount("FAILED", "PROVIDER_FAILED", 2),
                        new FailureReasonCount("NO_SCHEDULE", "NOT_SCHEDULE_TALK", 1));
        List<FailedInterpretationJob> recent = queues.recentFailures(since, 50);
        assertThat(recent).extracting(FailedInterpretationJob::id).containsExactly(noSchedule, newer, older);
        assertThat(recent.getFirst().failureReason()).isEqualTo("NOT_SCHEDULE_TALK");
        assertThat(recent.getFirst().finishedAt()).isEqualTo(NOW.minusSeconds(1_800));
    }

    @Test
    void rosterRunsAreTheQueuedAndRunningOnesAndAnExpiredLeaseIsMarked() {
        UUID rosterId = roster();
        UUID running = run(rosterId, "RUNNING", NOW.minusSeconds(900), NOW.minusSeconds(60));
        UUID queued = run(rosterId, "QUEUED", NOW.minusSeconds(120), null);
        run(rosterId, "DONE", NOW.minusSeconds(3_600), null);

        List<QueuedRosterSolveRun> rows = queues.rosterSolveRuns(EnumSet.allOf(RosterQueueStatus.class), NOW, 50);

        assertThat(rows).extracting(QueuedRosterSolveRun::id).containsExactly(running, queued);
        assertThat(rows).extracting(QueuedRosterSolveRun::leaseExpired).containsExactly(true, false);
        assertThat(rows.getFirst().rosterId()).isEqualTo(rosterId);
        assertThat(rows.getFirst().kind()).isEqualTo("FULL");
        assertThat(queues.rosterSolveRuns(EnumSet.of(RosterQueueStatus.QUEUED), NOW, 50))
                .extracting(QueuedRosterSolveRun::id)
                .containsExactly(queued);
    }

    @Test
    void supportCasesAreTheTriagingInvestigatingAndUnpostedOnes() {
        UUID triaging = reportCase("TRIAGING", NOW.minusSeconds(300), null, null);
        UUID unposted = reportCase("AWAITING", NOW.minusSeconds(200), null, null);
        UUID investigating = reportCase("INVESTIGATING", NOW.minusSeconds(100), NOW.minusSeconds(150), "ref-1");
        reportCase("AWAITING", NOW.minusSeconds(400), NOW.minusSeconds(390), "ref-2");
        reportCase("AWAITING", NOW.minusSeconds(500), NOW.minusSeconds(490), null);

        List<QueuedSupportCase> rows = queues.supportCases(50);

        assertThat(rows).extracting(QueuedSupportCase::id).containsExactly(triaging, unposted, investigating);
        assertThat(rows)
                .extracting(QueuedSupportCase::lane)
                .containsExactly(
                        QueuedSupportCase.Lane.TRIAGING,
                        QueuedSupportCase.Lane.UNPOSTED,
                        QueuedSupportCase.Lane.INVESTIGATING);
        assertThat(rows.getFirst().ownerId()).isEqualTo(userId);
    }

    @Test
    void marketingPushIsOneRowPerCampaignWithRecipientsLeft() {
        UUID adminId = admin();
        UUID first = campaign(adminId, NOW.minusSeconds(600));
        UUID second = campaign(adminId, NOW.minusSeconds(300));
        UUID done = campaign(adminId, NOW.minusSeconds(900));
        recipient(first, user(), "PENDING", null);
        recipient(first, user(), "CLAIMED", NOW.minusSeconds(400));
        recipient(first, user(), "CLAIMED", NOW.minusSeconds(10));
        recipient(second, user(), "PENDING", null);
        recipient(done, user(), "SENT", NOW.minusSeconds(800));

        List<QueuedMarketingPush> rows = queues.marketingPush(NOW.minusSeconds(300), 50);

        assertThat(rows).extracting(QueuedMarketingPush::campaignId).containsExactly(first, second);
        QueuedMarketingPush head = rows.getFirst();
        assertThat(head.pending()).isEqualTo(1);
        assertThat(head.claimed()).isEqualTo(2);
        assertThat(head.claimStale()).isEqualTo(1);
        assertThat(head.oldestClaimedAt()).isEqualTo(NOW.minusSeconds(400));
        assertThat(head.campaignStatus()).isEqualTo("SENDING");
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "u-" + id.toString().substring(0, 12));
        return id;
    }

    private UUID job(String status, Instant queuedAt, Instant startedAt, Instant finishedAt, String reason) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO interpretation_jobs (id, user_id, input_source, status, created_at, queued_at, started_at,
                                                 finished_at, failure_reason)
                VALUES (?, ?, 'TEXT', ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                status,
                ts(queuedAt),
                ts(queuedAt),
                ts(startedAt),
                ts(finishedAt),
                reason);
        return id;
    }

    private UUID roster() {
        UUID teamId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                teamId,
                new byte[] {1});
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO rosters (id, team_id, title_enc, start_date, end_date, mode, status, created_at, updated_at,
                                     holiday_mode, swap_enabled, swap_owner_approval, swap_lock_hours)
                VALUES (?, ?, ?, DATE '2026-12-01', DATE '2026-12-31', 'DIRECT', 'DRAFT', now(), now(), 'NONE', false,
                        false, 0)
                """,
                id,
                teamId,
                new byte[] {1});
        return id;
    }

    private UUID run(UUID rosterId, String status, Instant queuedAt, Instant leaseUntil) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO roster_solve_runs (id, roster_id, kind, status, triggered_by, keep_manual, allow_short_cells,
                                               seed_offset, time_limit_seconds, created_at, queued_at, lease_until)
                VALUES (?, ?, 'FULL', ?, 'OWNER', false, false, 0, 10, ?, ?, ?)
                """,
                id,
                rosterId,
                status,
                ts(queuedAt),
                ts(queuedAt),
                ts(leaseUntil));
        return id;
    }

    private UUID reportCase(String state, Instant createdAt, Instant postAttemptedAt, String messageRef) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO support_cases (id, kind, target_type, target_id, owner_id, state, topic, created_at, updated_at,
                                           ops_post_attempted_at, ops_message_ref)
                VALUES (?, 'REPORT', 'USER', ?, ?, ?, 'REPORT', ?, ?, ?, ?)
                """,
                id,
                UUID.randomUUID(),
                userId,
                state,
                ts(createdAt),
                ts(createdAt),
                ts(postAttemptedAt),
                messageRef);
        return id;
    }

    private UUID admin() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO admins (id, email, password_hash, role) VALUES (?, ?, 'x', 'OWNER')",
                id,
                "queue-" + id + "@omnime.test");
        return id;
    }

    private UUID campaign(UUID adminId, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO marketing_push_campaigns (id, title, body, test, requested_by, idempotency_key, status, targeted,
                                                      created_at)
                VALUES (?, '제목', '본문', false, ?, ?, 'SENDING', 3, ?)
                """,
                id,
                adminId,
                id.toString(),
                ts(createdAt));
        return id;
    }

    private void recipient(UUID campaignId, UUID recipientId, String status, Instant claimedAt) {
        jdbc.update(
                "INSERT INTO marketing_push_recipients (campaign_id, user_id, status, claimed_at) VALUES (?, ?, ?, ?)",
                campaignId,
                recipientId,
                status,
                ts(claimedAt));
    }

    private static Timestamp ts(Instant at) {
        return at == null ? null : Timestamp.from(at);
    }
}
