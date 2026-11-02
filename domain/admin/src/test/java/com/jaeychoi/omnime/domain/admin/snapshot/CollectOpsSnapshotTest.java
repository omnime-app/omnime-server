package com.jaeychoi.omnime.domain.admin.snapshot;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class CollectOpsSnapshotTest {

    private static final Instant NOW = Instant.parse("2026-11-02T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final List<OpsSnapshot> stored = new ArrayList<>();
    private final List<Map<String, Long>> appended = new ArrayList<>();
    private final List<Instant> purgedBefore = new ArrayList<>();

    private final OpsSnapshotStore store = new OpsSnapshotStore() {
        @Override
        public void putLatest(OpsSnapshot snapshot) {
            stored.add(snapshot);
        }

        @Override
        public Optional<OpsSnapshot> latest() {
            return stored.isEmpty() ? Optional.empty() : Optional.of(stored.getLast());
        }
    };

    private final OpsSnapshotHistory history = new OpsSnapshotHistory() {
        @Override
        public void append(Instant capturedAt, Map<String, Long> gauges) {
            appended.add(gauges);
        }

        @Override
        public int purgeBefore(Instant before) {
            purgedBefore.add(before);
            return 0;
        }

        @Override
        public List<OpsTrend.TrendBucket> peaks(Instant from, Instant to, Duration bucket) {
            return List.of();
        }
    };

    private static OpsSnapshot.DatabaseReadings database() {
        return new OpsSnapshot.DatabaseReadings(
                new OpsSnapshot.InterpretationJobs(3, NOW.minusSeconds(41), 1, NOW.minusSeconds(5), 0, 2),
                new OpsSnapshot.RosterSolveRuns(0, null, 1, 0),
                new OpsSnapshot.SupportCases(0, null, 1, NOW.minusSeconds(600), 0, null),
                new OpsSnapshot.MarketingPush(0, 0, 0),
                new OpsSnapshot.PollRooms(2, NOW.minusSeconds(30)),
                new OpsSnapshot.CalendarConnections(4, 1, NOW.minusSeconds(3600)),
                new OpsSnapshot.PendingActions(1, NOW.minusSeconds(120), 0),
                new OpsSnapshot.IntegrationDisconnects(0, null));
    }

    private CollectOpsSnapshot collector(OpsRedisReadings redis, OpsQueueReadings queues) {
        return new CollectOpsSnapshot(
                redis,
                queues,
                () -> new OpsSnapshot.ProcessReadings(512L * 1024 * 1024, null, 12L, null, 0.153, 80L, 2L, 8L, 0L),
                store,
                history,
                CLOCK,
                Duration.ofDays(7),
                Duration.ofMinutes(10),
                Duration.ofMinutes(10));
    }

    @Test
    void keepsTheDatabaseSideWhenRedisCannotBeRead() {
        OpsSnapshot snapshot = collector(
                        now -> {
                            throw new IllegalStateException("redis down");
                        },
                        cutoffs -> database())
                .collect();

        assertThat(snapshot.redis()).isNull();
        assertThat(snapshot.database()).isNotNull();
        assertThat(stored).containsExactly(snapshot);
        assertThat(appended.getFirst()).doesNotContainKey("redis.interpretationJobs");
        assertThat(appended.getFirst()).containsEntry("interpretationJobs.pending", 3L);
    }

    @Test
    void passesCutoffsAndPurgesPastTheRetention() {
        List<OpsQueueReadings.Cutoffs> seen = new ArrayList<>();

        collector(now -> null, cutoffs -> {
                    seen.add(cutoffs);
                    return database();
                })
                .collect();

        assertThat(seen.getFirst().interpretationStuckBefore()).isEqualTo(NOW.minus(Duration.ofMinutes(10)));
        assertThat(purgedBefore).containsExactly(NOW.minus(Duration.ofDays(7)));
    }

    @Test
    void flattensCountsAgesAndProcessMetricsWithoutInventingMissingValues() {
        OpsSnapshot snapshot = collector(now -> null, cutoffs -> database()).collect();

        Map<String, Long> gauges = snapshot.gauges();

        assertThat(gauges)
                .containsEntry("interpretationJobs.oldestPendingAgeSeconds", 41L)
                .containsEntry("calendarConnections.oldestSyncedAgeSeconds", 3600L)
                .containsEntry("process.heapUsedMiB", 512L)
                .containsEntry("process.cpuPermille", 153L)
                .containsEntry("process.gcPauseMaxMillis", 12L)
                .doesNotContainKey("rosterSolveRuns.oldestQueuedAgeSeconds")
                .doesNotContainKey("process.heapMaxMiB")
                .doesNotContainKey("process.gcPauseTotalMillis");
    }

    @Test
    void servesTheSameSnapshotWithinTheReuseWindow() {
        AtomicInteger reads = new AtomicInteger();
        OpsSnapshotStore counting = new OpsSnapshotStore() {
            @Override
            public void putLatest(OpsSnapshot snapshot) {}

            @Override
            public Optional<OpsSnapshot> latest() {
                reads.incrementAndGet();
                return Optional.empty();
            }
        };
        MutableClock clock = new MutableClock(NOW);
        GetOpsSnapshot get = new GetOpsSnapshot(counting, clock, Duration.ofSeconds(10));

        get.latest();
        get.latest();
        clock.now = NOW.plusSeconds(9);
        get.latest();
        clock.now = NOW.plusSeconds(10);
        get.latest();

        assertThat(reads).hasValue(2);
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
