package com.jaeychoi.omnime.app.api.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.app.api.config.RosterProperties;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.request.AdvanceRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.InMemoryRosterRequests;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestEvents;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestLock;
import com.jaeychoi.omnime.domain.roster.request.RosterRequestWindow;
import com.jaeychoi.omnime.domain.roster.solve.InMemoryRosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.QueueRosterSolve;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveQueue;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveSettings;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;

/**
 * 한 회차에 한 대만 돌고(잠금을 못 잡으면 거른다), 잡았으면 batch씩 끝까지 마감할 것을 닫고 마감 하루 전을 알리고 마감이 지난 근무 바꾸기를 닫고
 * 반드시 놓는다. 닫기가 먼저라 이미 마감이 지난 근무표에 "내일 마감돼요"가 가지 않고, 두 번 돌아도 같은 알림은 다시 가지 않는다.
 */
class RosterRequestWorkerTest {

    private static final Instant NOW = Instant.parse("2026-11-25T09:00:00Z");
    private static final RosterProperties PROPERTIES =
            new RosterProperties(new RosterProperties.Requests(Duration.ofMinutes(1), 1), null);
    private static final UUID TEAM = UUID.randomUUID();
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID MINJI = UUID.randomUUID();

    private final InMemoryRosters rosters = new InMemoryRosters();
    private final InMemoryRosterRequests requests = new InMemoryRosterRequests();
    private final FixedRosterTeams teams = new FixedRosterTeams().team(TEAM, OWNER, Set.of(OWNER, MINJI));
    private final FakeLock lock = new FakeLock();
    private final List<String> notices = new ArrayList<>();
    private final InMemoryRosterSolveRuns solveRuns = new InMemoryRosterSolveRuns();
    private final List<UUID> queued = new ArrayList<>();
    private final InMemoryRosterSwaps swaps = new InMemoryRosterSwaps(rosters);
    private final List<String> swapNotices = new ArrayList<>();
    private final List<Roster> due = new ArrayList<>();
    private final Roster soon = requesting(NOW.plus(Duration.ofHours(5)));

    {
        for (int index = 0; index < 3; index++) {
            due.add(requesting(NOW.minusSeconds(index)));
        }
    }

    @Test
    void closesEveryDueRosterBatchByBatchUnderTheLockAndReleasesIt() {
        worker().advance();
        worker().advance();

        assertThat(due).allSatisfy(roster -> {
            assertThat(rosters.find(roster.id()).orElseThrow().status()).isEqualTo(RosterStatus.CHOOSING);
            assertThat(solveRuns.all())
                    .as("닫으면 계산(또는 신청 때문에 생긴 부족)이 하나 적힌다")
                    .filteredOn(run -> run.rosterId().equals(roster.id()))
                    .hasSize(1);
        });
        assertThat(solveRuns.any(soon.id())).isFalse();
        assertThat(notices).filteredOn(notice -> notice.startsWith("due:")).containsExactly("due:" + MINJI);
        assertThat(lock.ttl).isEqualTo(RosterRequestWorker.LOCK_TTL);
        assertThat(lock.released).containsExactly("token-1", "token-2");
    }

    /** 마감이 지난 열린 근무 바꾸기는 같은 회차에 EXPIRED로 닫히고, 다음 회차에는 다시 닫히지 않는다(알림 한 번). */
    @Test
    void closesSwapsPastTheirDeadlineOnceAcrossPasses() {
        RosterSwap late = openSwap(NOW.minusSeconds(1));
        RosterSwap early = openSwap(NOW.plusSeconds(60));

        worker().advance();
        worker().advance();

        assertThat(swaps.find(late.id()).orElseThrow().status()).isEqualTo(SwapStatus.EXPIRED);
        assertThat(swaps.find(early.id()).orElseThrow().status()).isEqualTo(SwapStatus.PENDING_ACCEPT);
        assertThat(swapNotices).containsExactly("closed:" + late.id() + ":EXPIRED");
    }

    @Test
    void skipsThePassWhenAnotherInstanceHoldsTheLock() {
        lock.held = true;

        worker().advance();

        assertThat(due).allSatisfy(roster -> assertThat(
                        rosters.find(roster.id()).orElseThrow().status())
                .isEqualTo(RosterStatus.REQUESTING));
        assertThat(notices).isEmpty();
        assertThat(lock.released).isEmpty();
    }

    @Test
    void skipsThePassWhenTheLockIsUnreachable() {
        lock.unreachable = true;

        worker().advance();

        assertThat(notices).isEmpty();
    }

    private RosterRequestWorker worker() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        RosterGate gate = new RosterGate(rosters, teams);
        CheckRoster check = new CheckRoster(rosters, gate, (from, to) -> Set.of(), requests);
        QueueRosterSolve queue = new QueueRosterSolve(
                solveRuns,
                new RosterSolveQueue() {
                    @Override
                    public void enqueue(UUID runId) {
                        queued.add(runId);
                    }

                    @Override
                    public Optional<UUID> poll(Duration timeout) {
                        return Optional.empty();
                    }
                },
                (roster, run, count) -> notices.add("run:" + roster.id()),
                check,
                Runnable::run,
                RosterSolveSettings.defaults());
        RosterRequestWindow window =
                new RosterRequestWindow(rosters, gate, teams, check, requests, events(), queue, clock);
        RosterSwapEvents swapEvents = new RosterSwapEvents() {
            @Override
            public void closed(Roster roster, RosterSwap swap, UUID by) {
                swapNotices.add("closed:" + swap.id() + ":" + swap.status());
            }
        };
        return new RosterRequestWorker(
                new AdvanceRosterRequests(rosters, window, clock),
                new ExpireRosterSwaps(rosters, swaps, swapEvents, clock),
                lock,
                PROPERTIES);
    }

    /** 근무표 하나에 걸린 넘기기 요청 — 칸은 날마다 달라 열린 요청끼리 겹치지 않는다. */
    private RosterSwap openSwap(Instant deadline) {
        LocalDate day = LocalDate.of(2026, 12, 1)
                .plusDays(swaps.listByRoster(soon.id(), Set.of()).size());
        RosterSwap swap = RosterSwap.create(
                soon.id(),
                SwapKind.GIVE,
                MINJI,
                OWNER,
                null,
                deadline,
                true,
                List.of(new SwapCell(SwapCell.Side.FROM, MINJI, day, "open", RosterFixtures.BARISTA)),
                NOW.minusSeconds(3600));
        swaps.insert(swap);
        return swap;
    }

    private Roster requesting(Instant deadline) {
        Roster roster = new Roster(
                UUID.randomUUID(),
                TEAM,
                "12월 근무표",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 14),
                RosterMode.REQUESTS,
                RosterStatus.REQUESTING,
                deadline,
                RosterFixtures.cafe(),
                null,
                0,
                OWNER,
                NOW,
                NOW,
                ZoneId.of("Asia/Seoul"),
                RosterDetails.none(),
                null,
                0);
        rosters.insert(
                roster,
                List.of(
                        new RosterMember(OWNER, OWNER, List.of(RosterFixtures.BARISTA), null, MemberJoin.START),
                        new RosterMember(MINJI, MINJI, List.of(RosterFixtures.BARISTA), null, MemberJoin.START)),
                List.of());
        return roster;
    }

    private RosterRequestEvents events() {
        return new RosterRequestEvents() {
            @Override
            public void opened(Roster roster, Collection<UUID> recipients) {}

            @Override
            public void due(Roster roster, Collection<UUID> recipients) {
                recipients.forEach(user -> notices.add("due:" + user));
            }

            @Override
            public void reminded(Roster roster, LocalDate day, Collection<UUID> recipients) {}

            @Override
            public void deadlineChanged(Roster roster, Collection<UUID> recipients) {}

            @Override
            public void asked(Roster roster, RosterAsk ask) {}

            @Override
            public void answered(Roster roster, RosterAsk ask) {}
        };
    }

    private static final class FakeLock implements RosterRequestLock {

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
