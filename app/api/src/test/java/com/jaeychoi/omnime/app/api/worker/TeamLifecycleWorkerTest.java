package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.app.api.worker.run.ObservedWorkerRuns;
import com.jaeychoi.omnime.domain.admin.worker.WorkerOutcome;
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.InMemoryTeams;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.TeamStatus;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.lifecycle.TeamLifecycleLock;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

/** 한 회차에 한 대만 돌고(잠금을 못 잡으면 거른다), 잡았으면 반드시 놓고, 한 단계가 넘어져도 다음 단계는 돈다. */
class TeamLifecycleWorkerTest {

    private static final Instant CREATED = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock LATER = Clock.fixed(CREATED.plus(Duration.ofDays(11)), ZoneOffset.UTC);
    private static final TeamProperties PROPERTIES = new TeamProperties(
            null, new TeamProperties.Lifecycle(Duration.ofMinutes(5), 100, Duration.ofDays(3)), null, null);

    private final InMemoryTeams teams = new InMemoryTeams();
    private final FakeLock lock = new FakeLock();
    private final UUID team = endingTeam();

    @Test
    void skipsThePassWhenAnotherInstanceHoldsTheLock() {
        lock.held = true;

        worker(teams).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(lock.released).isEmpty();
    }

    @Test
    void skipsThePassWhenTheLockIsUnreachable() {
        lock.unreachable = true;

        worker(teams).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    void runsEveryStepUnderTheLockAndReleasesIt() {
        worker(teams).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(lock.ttl).isEqualTo(TeamLifecycleWorker.LOCK_TTL);
        assertThat(lock.released).containsExactly("token-1");
    }

    @Test
    void keepsGoingWhenOneStepFailsAndStillReleasesTheLock() {
        Teams failingNotice = (Teams) Proxy.newProxyInstance(
                Teams.class.getClassLoader(), new Class<?>[] {Teams.class}, (proxy, method, args) -> {
                    if (method.getName().equals("endingNoticeDue")) {
                        throw new IllegalStateException("database is down");
                    }
                    try {
                        return method.invoke(teams, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });

        worker(failingNotice).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(lock.released).containsExactly("token-1");
    }

    @Test
    void recordsAHeldLockAsASkippedRun() {
        lock.held = true;
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(teams), "advance");

        assertThat(runs.last().workerName()).isEqualTo("TeamLifecycleWorker.advance");
        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.SKIPPED_LOCK);
        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    void recordsWhatTheRunDidWhileDoingTheSameWork() {
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(teams), "advance");

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(lock.released).containsExactly("token-1");
        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.OK);
        assertThat(runs.last().processed()).contains(1);
    }

    @Test
    void recordsAnUnreachableLockAsAFailedRun() {
        lock.unreachable = true;
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(teams), "advance");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(runs.last().errorSummary())
                .get()
                .extracting(summary -> summary.text())
                .isEqualTo("IllegalStateException: failed inside the run");
    }

    private TeamLifecycleWorker worker(Teams source) {
        return new TeamLifecycleWorker(
                new AdvanceTeamLifecycle(
                        source, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, Duration.ofDays(3), LATER),
                lock,
                PROPERTIES);
    }

    private UUID endingTeam() {
        return new CreateTeam(
                        teams,
                        userId -> new TeamAllowance(5, 10),
                        TeamFixtures.DIGEST,
                        Clock.fixed(CREATED, ZoneOffset.UTC))
                .create(
                        UUID.randomUUID(),
                        new TeamDraft(
                                "제주 여행",
                                null,
                                null,
                                "#FF8A00",
                                null,
                                JoinPolicy.AUTO,
                                CREATED.plus(Duration.ofDays(10)),
                                EndPolicy.ARCHIVE))
                .team()
                .id();
    }

    private static final class FakeLock implements TeamLifecycleLock {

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
