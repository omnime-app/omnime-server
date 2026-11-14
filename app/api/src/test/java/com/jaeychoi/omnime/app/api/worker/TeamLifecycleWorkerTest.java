package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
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
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

/** 회차마다 세 단계를 차례로 돌고, 한 단계가 넘어져도 다음 단계는 돈다. 여러 대가 함께 도는 경우는 {@code ScheduledPushWorkersConcurrencyE2ETest}가 본다. */
class TeamLifecycleWorkerTest {

    private static final Instant CREATED = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock LATER = Clock.fixed(CREATED.plus(Duration.ofDays(11)), ZoneOffset.UTC);
    private static final TeamProperties PROPERTIES = new TeamProperties(
            null, new TeamProperties.Lifecycle(Duration.ofMinutes(5), 100, Duration.ofDays(3)), null, null);

    private final InMemoryTeams teams = new InMemoryTeams();
    private final UUID team = endingTeam();

    @Test
    void runsEveryStep() {
        worker(teams).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
    }

    @Test
    void keepsGoingWhenOneStepFails() {
        worker(failingNotice()).advance();

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
    }

    @Test
    void recordsWhatTheRunDidWhileDoingTheSameWork() {
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(teams), "advance");

        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(runs.last().workerName()).isEqualTo("TeamLifecycleWorker.advance");
        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.OK);
        assertThat(runs.last().processed()).contains(1);
    }

    /** 단계 하나가 넘어지면 회차는 실패로 남고, 다음 단계는 그대로 돈다. */
    @Test
    void recordsASwallowedStepFailureAsAFailedRun() {
        ObservedWorkerRuns runs = new ObservedWorkerRuns();

        runs.run(worker(failingNotice()), "advance");

        assertThat(runs.last().outcome()).isEqualTo(WorkerOutcome.FAILED);
        assertThat(teams.team(team).status()).isEqualTo(TeamStatus.ARCHIVED);
    }

    /** 곧 끝남 찾기에서 넘어지는 저장소. 나머지는 그대로 넘긴다. */
    private Teams failingNotice() {
        return (Teams) Proxy.newProxyInstance(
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
    }

    private TeamLifecycleWorker worker(Teams source) {
        return new TeamLifecycleWorker(
                new AdvanceTeamLifecycle(
                        source, TeamSchedules.NONE, TeamEvents.NONE, TeamIntegrations.NONE, Duration.ofDays(3), LATER),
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
}
