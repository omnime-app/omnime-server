package com.jaeychoi.omnime.domain.admin.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class ListOpsQueuesTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");

    private final RecordingQueues queues = new RecordingQueues();
    private final ListOpsQueues list =
            new ListOpsQueues(queues, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(10), Duration.ofMinutes(5));

    @Test
    void asksOneRowMoreThanTheLimitAndCutsItToTellThereIsMore() {
        queues.jobs =
                IntStream.range(0, ListOpsQueues.LIMIT + 1).mapToObj(i -> job()).toList();

        OpsQueuePage<QueuedInterpretationJob> page = list.interpretationJobs(null);

        assertThat(queues.limit).isEqualTo(ListOpsQueues.LIMIT + 1);
        assertThat(page.rows()).hasSize(ListOpsQueues.LIMIT);
        assertThat(page.more()).isTrue();
        assertThat(page.readAt()).isEqualTo(NOW);
        assertThat(page.limit()).isEqualTo(ListOpsQueues.LIMIT);
    }

    @Test
    void aShortQueueHasNothingMore() {
        queues.jobs = List.of(job());

        assertThat(list.interpretationJobs(InterpretationQueueStatus.PENDING).more())
                .isFalse();
    }

    @Test
    void noStatusMeansBothOpenStatusesAndTheStuckCutoffComesFromTheSetting() {
        list.interpretationJobs(null);
        assertThat(queues.interpretationStatuses).isEqualTo(EnumSet.allOf(InterpretationQueueStatus.class));
        assertThat(queues.cutoff).isEqualTo(NOW.minus(Duration.ofMinutes(10)));

        list.interpretationJobs(InterpretationQueueStatus.RUNNING);
        assertThat(queues.interpretationStatuses).containsExactly(InterpretationQueueStatus.RUNNING);

        list.rosterSolveRuns(null);
        assertThat(queues.rosterStatuses).isEqualTo(EnumSet.allOf(RosterQueueStatus.class));
        assertThat(queues.cutoff).isEqualTo(NOW);

        list.marketingPush();
        assertThat(queues.cutoff).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
    }

    @Test
    void failuresCountTheLastDayAndCarryTheRecentOnes() {
        queues.failures = new ArrayList<>(IntStream.range(0, ListOpsQueues.LIMIT + 1)
                .mapToObj(i -> new FailedInterpretationJob(
                        UUID.randomUUID(), UUID.randomUUID(), "FAILED", "TIMED_OUT", "TEXT", null, NOW, NOW, 1))
                .toList());
        queues.reasons = List.of(new FailureReasonCount("FAILED", "TIMED_OUT", 51));

        InterpretationFailures failures = list.interpretationFailures();

        assertThat(failures.since()).isEqualTo(NOW.minus(Duration.ofHours(24)));
        assertThat(queues.cutoff).isEqualTo(NOW.minus(Duration.ofHours(24)));
        assertThat(failures.reasons()).containsExactly(new FailureReasonCount("FAILED", "TIMED_OUT", 51));
        assertThat(failures.recent()).hasSize(ListOpsQueues.LIMIT);
        assertThat(failures.more()).isTrue();
    }

    private static QueuedInterpretationJob job() {
        return new QueuedInterpretationJob(
                UUID.randomUUID(), UUID.randomUUID(), "PENDING", "TEXT", null, NOW, null, 0, 0, false);
    }

    private static final class RecordingQueues implements OpsQueueRepository {

        List<QueuedInterpretationJob> jobs = List.of();
        List<FailedInterpretationJob> failures = List.of();
        List<FailureReasonCount> reasons = List.of();
        Set<InterpretationQueueStatus> interpretationStatuses;
        Set<RosterQueueStatus> rosterStatuses;
        Instant cutoff;
        int limit;

        @Override
        public List<QueuedInterpretationJob> interpretationJobs(
                Set<InterpretationQueueStatus> statuses, Instant stuckBefore, int limit) {
            this.interpretationStatuses = statuses;
            this.cutoff = stuckBefore;
            this.limit = limit;
            return jobs;
        }

        @Override
        public List<FailureReasonCount> failureReasons(Instant since) {
            this.cutoff = since;
            return reasons;
        }

        @Override
        public List<FailedInterpretationJob> recentFailures(Instant since, int limit) {
            this.limit = limit;
            return failures;
        }

        @Override
        public List<QueuedRosterSolveRun> rosterSolveRuns(Set<RosterQueueStatus> statuses, Instant now, int limit) {
            this.rosterStatuses = statuses;
            this.cutoff = now;
            return List.of();
        }

        @Override
        public List<QueuedSupportCase> supportCases(int limit) {
            return List.of();
        }

        @Override
        public List<QueuedMarketingPush> marketingPush(Instant claimStaleBefore, int limit) {
            this.cutoff = claimStaleBefore;
            return List.of();
        }
    }
}
