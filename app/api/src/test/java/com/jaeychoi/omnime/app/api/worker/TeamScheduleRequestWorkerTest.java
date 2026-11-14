package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.ObservedWorkerRuns;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.expiry.ExpireTeamScheduleRequests;
import com.jaeychoi.omnime.domain.schedule.team.expiry.TeamScheduleRequestLock;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 한 회차에 한 대만 돌고(잠금을 못 잡으면 거른다), 잡았으면 닫을 것을 닫고 반드시 놓는다. */
class TeamScheduleRequestWorkerTest {

    private static final OffsetDateTime START = OffsetDateTime.parse("2026-10-05T10:00:00+09:00");
    private static final Instant ASKED = Instant.parse("2026-10-04T03:00:00Z");
    private static final TeamProperties PROPERTIES =
            new TeamProperties(null, null, new TeamProperties.ScheduleRequests(Duration.ofMinutes(5), 100), null);
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID INVITED = UUID.randomUUID();

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final FakeLock lock = new FakeLock();
    private final Schedule meeting = schedules.save(Schedule.create(
            OWNER, new NewSchedule("회의", null, START, START.plusHours(1), false, "Asia/Seoul", null, null, List.of())));
    private final TeamScheduleRequest invite =
            TeamScheduleRequest.pending(meeting.id(), INVITED, TeamRequestKind.INVITE, null, ASKED);

    {
        records.attach(meeting.id(), OWNER, UUID.randomUUID(), TeamAudience.ALL, true);
        records.save(invite);
    }

    @Test
    void closesWhatIsDueUnderTheLockAndReleasesIt() {
        worker().expire();

        assertThat(records.requestsOf(meeting.id(), INVITED))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.EXPIRED));
        assertThat(lock.ttl).isEqualTo(TeamScheduleRequestWorker.LOCK_TTL);
        assertThat(lock.released).containsExactly("token-1");
    }

    @Test
    void skipsThePassWhenAnotherInstanceHoldsTheLock() {
        lock.held = true;

        worker().expire();

        assertThat(records.requestsOf(meeting.id(), INVITED))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.PENDING));
        assertThat(lock.released).isEmpty();
    }

    @Test
    void skipsThePassWhenTheLockIsUnreachable() {
        lock.unreachable = true;

        worker().expire();

        assertThat(records.requestsOf(meeting.id(), INVITED))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.PENDING));
    }

    /** 잠금 때문에 거른 회차는 워커 표에 "잠금으로 거름"으로 남는다(모임 수명 작업에서 옮겨 온 시험 — 그 작업에는 이제 잠금이 없다). */
    @Test
    void recordsAHeldLockAsASkippedRun() {
        lock.held = true;
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(), "expire");

        assertThat(runs.last().workerName()).isEqualTo("TeamScheduleRequestWorker.expire");
        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.SKIPPED_LOCK);
    }

    @Test
    void recordsAnUnreachableLockAsAFailedRun() {
        lock.unreachable = true;
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(), "expire");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(runs.last().errorSummary())
                .get()
                .extracting(summary -> summary.text())
                .isEqualTo("IllegalStateException: failed inside the run");
    }

    private TeamScheduleRequestWorker worker() {
        Clock afterStart = Clock.fixed(START.plusMinutes(5).toInstant(), ZoneOffset.UTC);
        return new TeamScheduleRequestWorker(
                new ExpireTeamScheduleRequests(
                        records, schedules, new InMemoryScheduleOccurrenceOverrides(schedules), afterStart),
                lock,
                PROPERTIES);
    }

    private static final class FakeLock implements TeamScheduleRequestLock {

        private boolean held;
        private boolean unreachable;
        private Duration ttl;
        private int issued;
        private final List<String> released = new ArrayList<>();

        @Override
        public Optional<String> tryAcquire(Duration ttl) {
            if (unreachable) {
                throw new IllegalStateException("redis is down");
            }
            this.ttl = ttl;
            return held ? Optional.empty() : Optional.of("token-" + ++issued);
        }

        @Override
        public void release(String token) {
            released.add(token);
        }
    }
}
