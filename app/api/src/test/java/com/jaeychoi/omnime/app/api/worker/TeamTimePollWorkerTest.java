package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.TeamProperties;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollLock;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;

/** 한 회차에 한 대만 돌고(잠금을 못 잡으면 거른다), 잡았으면 batch씩 끝까지 마감할 것을 마감하고 반드시 놓는다. */
class TeamTimePollWorkerTest {

    private static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");
    /** 10월 14일 오후 9시(서울) — 기본 마감. */
    private static final Instant DEADLINE = Instant.parse("2026-10-14T12:00:00Z");

    private static final TeamProperties PROPERTIES =
            new TeamProperties(null, null, null, new TeamProperties.TimePolls(Duration.ofMinutes(5), 1));
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID CREATOR = UUID.randomUUID();

    private final InMemoryTimePolls polls = new InMemoryTimePolls();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final FakeLock lock = new FakeLock();
    private final UUID team = teams.team("디자인팀", LEADER);
    private final List<TimePoll> created = new ArrayList<>();

    {
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        CreateTimePoll create =
                new CreateTimePoll(polls, teams, TeamTimePollEvents.NONE, Clock.fixed(NOW, ZoneOffset.UTC));
        for (int index = 0; index < 3; index++) {
            created.add(create.create(CREATOR, team, poll()));
        }
    }

    @Test
    void closesEveryDuePollBatchByBatchUnderTheLockAndReleasesIt() {
        worker().advance();

        assertThat(created).allSatisfy(poll -> assertThat(
                        polls.find(poll.id()).orElseThrow().closeReason())
                .isEqualTo(TimePollCloseReason.DEADLINE));
        assertThat(lock.ttl).isEqualTo(TeamTimePollWorker.LOCK_TTL);
        assertThat(lock.released).containsExactly("token-1");
    }

    @Test
    void skipsThePassWhenAnotherInstanceHoldsTheLock() {
        lock.held = true;

        worker().advance();

        assertThat(created)
                .allSatisfy(poll ->
                        assertThat(polls.find(poll.id()).orElseThrow().isOpen()).isTrue());
        assertThat(lock.released).isEmpty();
    }

    @Test
    void skipsThePassWhenTheLockIsUnreachable() {
        lock.unreachable = true;

        worker().advance();

        assertThat(created)
                .allSatisfy(poll ->
                        assertThat(polls.find(poll.id()).orElseThrow().isOpen()).isTrue());
    }

    private TeamTimePollWorker worker() {
        Clock atDeadline = Clock.fixed(DEADLINE, ZoneOffset.UTC);
        return new TeamTimePollWorker(
                new AdvanceTimePolls(
                        polls, new AdvanceTimePoll(polls, TeamTimePollEvents.NONE, atDeadline), atDeadline),
                lock,
                PROPERTIES);
    }

    private static NewTimePoll poll() {
        return new NewTimePoll(
                "회식",
                TeamCategoryType.PLAIN,
                TeamAudience.ALL,
                List.of(),
                null,
                TimePollUnit.TIME,
                TimePollDateMode.DATES,
                List.of(LocalDate.of(2026, 10, 15)),
                null,
                null,
                LocalTime.of(18, 0),
                LocalTime.of(22, 0),
                120,
                null,
                null,
                "Asia/Seoul",
                null,
                null,
                List.of(),
                TimePollReply.nothingWorks(),
                null);
    }

    private static final class FakeLock implements TeamTimePollLock {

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
