package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 신청·물어보기를 실제 Postgres에 건다 — 신청의 왕복과 잠근 말, 다시 보내면 앞의 날은 지움 표시, 하루 한 번 다시 알리기, 대기 중인
 * 물어보기는 한 칸에 하나·답은 한 번, 그리고 정기 작업의 고르기(마감·마감 하루 전 표시)와 {@code SKIP LOCKED}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcRosterRequestsTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-11-25T09:00:00Z");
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
    private JdbcRosterRequests requests;
    private JdbcRosterAsks asks;
    private UUID teamId;
    private UUID owner;
    private UUID minji;
    private Roster roster;

    @BeforeEach
    void setUp() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        rosters = new JdbcRosters(named, new TransactionTemplate(transactionManager), cipher);
        requests = new JdbcRosterRequests(named, cipher);
        asks = new JdbcRosterAsks(named);
        owner = user();
        minji = user();
        teamId = UUID.randomUUID();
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
                DEADLINE,
                RosterFixtures.cafe(),
                null,
                new RosterLimits(20, 1240, 62),
                RosterDetails.none(),
                ZoneId.of("Asia/Seoul"),
                NOW);
        rosters.insert(
                roster,
                List.of(new RosterMember(minji, minji, List.of(RosterFixtures.BARISTA), null, MemberJoin.START)),
                List.of());
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void aRequestsRosterKeepsItsTimezoneFromTheStart() {
        assertThat(rosters.find(roster.id()).orElseThrow().timezone()).isEqualTo(ZoneId.of("Asia/Seoul"));
    }

    @Test
    void roundTripsARequestLocksTheNoteAndKeepsOnlyTheLatestDays() {
        MemberRequest first = new MemberRequest(
                minji,
                List.of(
                        new RequestDay(DEC_1, RequestKind.SHIFT_WISH, OPEN),
                        new RequestDay(DEC_1.plusDays(2), RequestKind.UNAVAILABLE, null)),
                10,
                "주말엔 쉬고 싶어요",
                NOW);
        requests.replace(roster.id(), first, NOW);

        assertThat(requests.find(roster.id(), minji)).contains(first);
        byte[] raw =
                jdbc.queryForObject("SELECT note_enc FROM roster_requests WHERE member_id = ?", byte[].class, minji);
        assertThat(new String(raw, StandardCharsets.UTF_8)).doesNotContain("주말엔");

        MemberRequest second = new MemberRequest(
                minji, List.of(new RequestDay(DEC_1, RequestKind.OFF_WISH, null)), null, null, NOW.plusSeconds(60));
        requests.replace(roster.id(), second, NOW.plusSeconds(60));
        requests.withdrawDay(roster.id(), minji, DEC_1, RequestKind.UNAVAILABLE, NOW.plusSeconds(90));

        assertThat(requests.find(roster.id(), minji)).contains(second);
        assertThat(requests.all(roster.id()).of(minji)).contains(second);
        assertThat(requests.find(roster.id(), owner)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_request_days WHERE member_id = ?", Integer.class, minji))
                .as("다시 보내면 앞 줄은 지운다 — 최신만(재설계 5-4)")
                .isEqualTo(1);

        requests.withdrawDay(roster.id(), minji, DEC_1, RequestKind.OFF_WISH, NOW.plusSeconds(120));
        assertThat(requests.find(roster.id(), minji).orElseThrow().days()).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_request_days WHERE member_id = ?", Integer.class, minji))
                .as("물린 날도 줄째 지운다")
                .isZero();
    }

    @Test
    void remindsEachPersonOncePerDay() {
        assertThat(requests.markReminded(roster.id(), DEC_1.minusDays(10), List.of(minji, owner), NOW))
                .containsExactlyInAnyOrder(minji, owner);
        assertThat(requests.markReminded(roster.id(), DEC_1.minusDays(10), List.of(minji), NOW))
                .isEmpty();
        assertThat(requests.markReminded(roster.id(), DEC_1.minusDays(9), List.of(minji), NOW))
                .containsExactly(minji);
    }

    @Test
    void anAskIsPendingOncePerCellAndAnsweredOnce() {
        RosterAsk ask = RosterAsk.create(roster.id(), minji, DEC_1, OPEN, RosterFixtures.BARISTA, owner, NOW);
        asks.insert(ask);

        assertThat(asks.find(ask.id())).contains(ask);
        assertThat(asks.pending(roster.id(), minji, DEC_1, OPEN)).contains(ask);
        assertThatThrownBy(() -> asks.insert(
                        RosterAsk.create(roster.id(), minji, DEC_1, OPEN, RosterFixtures.BARISTA, owner, NOW)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        assertThat(asks.answer(ask.id(), AskStatus.ACCEPTED, NOW.plusSeconds(5)))
                .isTrue();
        assertThat(asks.answer(ask.id(), AskStatus.DECLINED, NOW.plusSeconds(6)))
                .isFalse();
        assertThat(asks.find(ask.id()).orElseThrow()).satisfies(found -> {
            assertThat(found.status()).isEqualTo(AskStatus.ACCEPTED);
            assertThat(found.respondedAt()).isEqualTo(NOW.plusSeconds(5));
        });
        assertThat(asks.pending(roster.id(), minji, DEC_1, OPEN)).isEmpty();
        RosterAsk again =
                RosterAsk.create(roster.id(), minji, DEC_1, OPEN, RosterFixtures.BARISTA, owner, NOW.plusSeconds(9));
        asks.insert(again);
        assertThat(asks.listByRoster(roster.id())).extracting(RosterAsk::id).containsExactly(again.id(), ask.id());
    }

    @Test
    void theWorkerFindsRequestingRostersByDeadlineAndMarksTheDueNoticeOnce() {
        rosters.locked(roster.id(), locked -> {
            locked.updateStatus(RosterStatus.REQUESTING, NOW);
            return true;
        });

        assertThat(rosters.requestsClosingBy(DEADLINE.minusSeconds(1), null, 10))
                .isEmpty();
        assertThat(rosters.requestsClosingBy(DEADLINE, null, 10)).containsExactly(roster.id());
        assertThat(rosters.requestsDueBy(DEADLINE, null, 10)).containsExactly(roster.id());
        assertThat(rosters.requestsDueBy(DEADLINE, roster.id(), 10)).isEmpty();

        assertThat(rosters.lockedIfFree(roster.id(), locked -> locked.markRequestsDueNotified(NOW)))
                .contains(true);
        assertThat(rosters.lockedIfFree(roster.id(), locked -> locked.markRequestsDueNotified(NOW)))
                .contains(false);
        assertThat(rosters.requestsDueBy(DEADLINE, null, 10)).isEmpty();

        rosters.locked(roster.id(), locked -> {
            locked.updateRequestDeadline(DEADLINE.plusSeconds(3600), NOW);
            return true;
        });
        assertThat(rosters.find(roster.id()).orElseThrow().requestDeadline()).isEqualTo(DEADLINE.plusSeconds(3600));
        assertThat(rosters.requestsDueBy(DEADLINE.plusSeconds(3600), null, 10))
                .as("마감을 옮기면 하루 전 알림 표시가 비워진다")
                .containsExactly(roster.id());
        assertThat(rosters.lockedIfFree(roster.id(), locked -> locked.markRequestsDueNotified(NOW)))
                .contains(true);
    }

    @Test
    void lockedIfFreeSkipsARosterSomeoneElseHolds() throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<?> holder = pool.submit(() -> rosters.locked(roster.id(), locked -> {
                held.countDown();
                try {
                    done.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return true;
            }));
            held.await(10, TimeUnit.SECONDS);

            Optional<Boolean> skipped = rosters.lockedIfFree(roster.id(), locked -> true);

            done.countDown();
            holder.get(10, TimeUnit.SECONDS);
            assertThat(skipped).isEmpty();
            assertThat(rosters.lockedIfFree(roster.id(), locked -> true)).contains(true);
        } finally {
            pool.shutdownNow();
        }
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사람-" + id);
        users.add(id);
        return id;
    }
}
