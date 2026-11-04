package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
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

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterDetails;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.roster.swap.AnswerRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.ExpireRosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.RequestRosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterBlocks;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwapStateException;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapInvitee;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무 바꾸기를 실제 Postgres에 건다 — 요청의 왕복과 잠근 말, "한 근무에 열린 요청 하나"의 부분 고유 색인, 조건부 쓰기, 게시본에 바꿈만 얹는
 * 다시 게시(다듬기를 다음 revision으로 옮기고 "바뀐 칸" 표시를 잇는다), 그리고 <b>동시에 두 번 수락·승인·요청해도 하나만 이기는지</b>(근무표
 * 행 잠금 + 조건부 쓰기). 대신할 사람 찾기는 동시에 맡아도 한 사람, 마지막 "어려워요"가 겹쳐도 한 번만 닫고, 모임장에게 알리기는 한 번.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcRosterSwapsTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_12 = DEC_1.plusDays(11);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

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
    private JdbcRosterSwaps swaps;
    private RequestRosterSwap request;
    private AnswerRosterSwap answer;
    private UUID teamId;
    private UUID owner;
    private UUID minji;
    private UUID seoyeon;
    private UUID junho;

    @BeforeEach
    void setUp() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        rosters = new JdbcRosters(named, new TransactionTemplate(transactionManager), cipher);
        swaps = new JdbcRosterSwaps(named, new TransactionTemplate(transactionManager), cipher);
        owner = user();
        minji = user();
        seoyeon = user();
        junho = user();
        teamId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                teamId,
                cipher.seal("카페팀"));
        FixedRosterTeams teams = new FixedRosterTeams().team(teamId, owner, Set.of(owner, minji, seoyeon, junho));
        RosterGate gate = new RosterGate(rosters, teams);
        CheckRoster check =
                new CheckRoster(rosters, gate, (from, to) -> Set.of(), new JdbcRosterRequests(named, cipher));
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        PublishRoster publish = new PublishRoster(rosters, gate, check, RosterCalendar.NONE, RosterEvents.NONE, clock);
        request = new RequestRosterSwap(rosters, gate, check, swaps, RosterBlocks.NONE, RosterSwapEvents.NONE, clock);
        answer = new AnswerRosterSwap(
                rosters, gate, teams, check, swaps, RosterBlocks.NONE, publish, RosterSwapEvents.NONE, clock);
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void roundTripsARequestWithItsCellsAndSealsTheMessage() {
        Roster roster = published();
        RosterSwap swap = RosterSwap.create(
                roster.id(),
                SwapKind.SWAP,
                minji,
                seoyeon,
                "토요일 저녁에 일이 생겼어요",
                NOW.plusSeconds(3600),
                true,
                List.of(
                        new SwapCell(SwapCell.Side.FROM, minji, DEC_12, OPEN, BARISTA),
                        new SwapCell(SwapCell.Side.TO, seoyeon, DEC_12, CLOSE, BARISTA)),
                NOW);

        swaps.insert(swap);

        assertThat(swaps.find(swap.id())).contains(swap);
        byte[] raw = jdbc.queryForObject("SELECT message_enc FROM roster_swaps WHERE id = ?", byte[].class, swap.id());
        assertThat(new String(raw, StandardCharsets.UTF_8)).doesNotContain("토요일");
        assertThat(swaps.listByRoster(roster.id(), Set.of(SwapStatus.PENDING_ACCEPT)))
                .containsExactly(swap);
        assertThat(swaps.listByRoster(roster.id(), Set.of(SwapStatus.APPLIED))).isEmpty();
        assertThat(swaps.open(roster.id())).containsExactly(swap);

        RosterSwap accepted = swap.accepted(SwapStatus.PENDING_APPROVAL, NOW.plusSeconds(60));
        assertThat(swaps.replace(accepted, SwapStatus.PENDING_ACCEPT)).isTrue();
        assertThat(swaps.replace(accepted, SwapStatus.PENDING_ACCEPT))
                .as("조건부 쓰기 — 이미 바뀌었다")
                .isFalse();
        assertThat(swaps.find(swap.id())).contains(accepted);
        assertThat(swaps.pendingApprovals(List.of(roster.id(), UUID.randomUUID())))
                .containsExactly(Map.entry(roster.id(), 1));
    }

    @Test
    void oneOpenRequestPerShiftIsTheRequestsJobAndCheckSevenSeesABreach() {
        Roster roster = published();
        RosterSwap first = give(roster, minji, seoyeon);
        swaps.insert(first);
        assertThatThrownBy(() -> request.request(
                        minji,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null)))
                .as("근무표 잠금 안에서 요청하는 쪽이 막는다(칸에 상태 복사·부분 유니크 없음, 재설계 5-4)")
                .isInstanceOfSatisfying(RosterSwapStateException.class, refused -> assertThat(refused.reason())
                        .isEqualTo(RosterSwapStateException.Reason.SHIFT_BUSY));
        assertThat(openSwapBreaches()).isZero();

        // 잠금을 거치지 않고 저장소에 바로 넣으면 DB는 막지 않는다 — 점검 ⑦이 잡는다.
        RosterSwap sneaked = give(roster, minji, junho);
        swaps.insert(sneaked);
        assertThat(openSwapBreaches()).isEqualTo(1);

        assertThat(swaps.replace(sneaked.closed(SwapStatus.CANCELLED, null, NOW), SwapStatus.PENDING_ACCEPT))
                .isTrue();
        assertThat(openSwapBreaches()).as("닫힌 요청은 세지 않는다").isZero();
        assertThat(swaps.listByRoster(roster.id(), Set.of()))
                .extracting(RosterSwap::status)
                .as("닫힌 요청도 남는다")
                .containsExactlyInAnyOrder(SwapStatus.CANCELLED, SwapStatus.PENDING_ACCEPT);
    }

    /** 점검 ⑦(invariants.sql roster_open_swap_cell_unique)이 고르는 줄 수. */
    private long openSwapBreaches() {
        ProdShapeChecks.Check check = ProdShapeChecks.all().stream()
                .filter(found -> found.name().equals("roster_open_swap_cell_unique"))
                .findFirst()
                .orElseThrow();
        return jdbc.queryForObject(check.countSql(), Long.class);
    }

    @Test
    void republishingMovesTheDraftAndCarriesTheSwapMarks() {
        Roster roster = published();
        UUID swapId = UUID.randomUUID();
        swaps.insert(new RosterSwap(
                swapId,
                roster.id(),
                SwapKind.GIVE,
                minji,
                junho,
                SwapStatus.PENDING_ACCEPT,
                null,
                NOW.plusSeconds(3600),
                true,
                false,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                NOW,
                NOW,
                List.of(new SwapCell(SwapCell.Side.FROM, minji, DEC_12, OPEN, BARISTA))));
        // 모임장이 초안(revision 2)에서 서연의 1일을 고쳐 두었다.
        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(
                    2,
                    List.of(new MemberDay(seoyeon, DEC_1)),
                    List.of(RosterAssignment.manual(seoyeon, DEC_1, CLOSE, BARISTA)),
                    NOW);
            return true;
        });
        RosterAssignment given = RosterAssignment.manual(junho, DEC_12, OPEN, BARISTA);
        List<RosterAssignment> next = List.of(RosterAssignment.manual(seoyeon, DEC_1, OPEN, BARISTA), given);

        rosters.locked(roster.id(), locked -> {
            locked.republish(
                    2,
                    next,
                    Map.of(),
                    Map.of(given.key(), swapId),
                    List.of(new MemberDay(minji, DEC_12), new MemberDay(junho, DEC_12)),
                    List.of(given),
                    NOW);
            return true;
        });

        Roster after = rosters.find(roster.id()).orElseThrow();
        assertThat(after.publishedRevision()).isEqualTo(2);
        assertThat(rosters.publishedSnapshot(roster.id()).orElseThrow().assignments())
                .containsExactlyInAnyOrderElementsOf(next);
        assertThat(rosters.snapshot(roster.id()).orElseThrow().assignments())
                .as("다듬기는 revision 3으로 옮기고 바뀌는 날만 바꾼다 — 모임장이 고친 칸은 그대로")
                .containsExactlyInAnyOrder(RosterAssignment.manual(seoyeon, DEC_1, CLOSE, BARISTA), given);
        assertThat(swaps.swappedCells(roster.id())).containsExactly(Map.entry(given.key(), swapId));
        assertThat(rosters.locked(roster.id(), locked -> locked.linkedCells(2)).orElseThrow())
                .filteredOn(linked -> linked.swapId() != null)
                .extracting(LinkedCell::cell)
                .containsExactly(given);

        rosters.locked(roster.id(), locked -> {
            locked.publish(3, SEOUL, Map.of(), List.of(), NOW);
            return true;
        });

        assertThat(swaps.swappedCells(roster.id()))
                .as("모임장이 다시 게시해도 그대로인 칸의 표시는 남는다")
                .containsExactly(Map.entry(new CellKey(junho, DEC_12, OPEN), swapId));
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_draft_cells WHERE roster_id = ? AND swap_id = ?",
                        Integer.class,
                        roster.id(),
                        swapId))
                .as("다듬기에도 남는다")
                .isEqualTo(1);
    }

    @Test
    void concurrentAcceptsAndApprovalsLetOnlyOneWin() throws Exception {
        Roster roster = published();
        RosterSwap swap = request.request(
                minji,
                roster.id(),
                new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null));

        List<Object> accepts =
                together(List.of(() -> answer.accept(junho, swap.id()), () -> answer.accept(junho, swap.id())));

        assertThat(accepts).filteredOn(RosterSwap.class::isInstance).hasSize(1);
        assertThat(accepts)
                .filteredOn(RosterSwapStateException.class::isInstance)
                .singleElement()
                .satisfies(refused -> assertThat(((RosterSwapStateException) refused).reason())
                        .isEqualTo(RosterSwapStateException.Reason.NOT_ALLOWED));

        List<Object> approvals = together(
                List.of(() -> answer.approve(owner, swap.id(), false), () -> answer.approve(owner, swap.id(), false)));

        assertThat(approvals).filteredOn(RosterSwap.class::isInstance).hasSize(1);
        assertThat(approvals)
                .filteredOn(RosterSwapStateException.class::isInstance)
                .hasSize(1);
        assertThat(rosters.find(roster.id()).orElseThrow().publishedRevision())
                .as("한 번만 다시 게시했다")
                .isEqualTo(2);
        assertThat(swaps.find(swap.id()).orElseThrow().status()).isEqualTo(SwapStatus.APPLIED);
        assertThat(rosters.publishedSnapshot(roster.id()).orElseThrow().assignments())
                .filteredOn(cell -> cell.date().equals(DEC_12))
                .extracting(RosterAssignment::memberId)
                .containsExactly(junho);
    }

    @Test
    void concurrentRequestsForTheSameShiftLetOnlyOneIn() throws Exception {
        Roster roster = published();

        List<Object> outcomes = together(List.of(
                () -> request.request(
                        minji,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null)),
                () -> request.request(
                        minji,
                        roster.id(),
                        new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, owner, null, null, null))));

        assertThat(outcomes).filteredOn(RosterSwap.class::isInstance).hasSize(1);
        assertThat(outcomes)
                .filteredOn(RosterSwapStateException.class::isInstance)
                .singleElement()
                .satisfies(refused -> assertThat(((RosterSwapStateException) refused).reason())
                        .isEqualTo(RosterSwapStateException.Reason.SHIFT_BUSY));
    }

    @Test
    void anOpenCallKeepsItsInviteesAndTheirAnswersAndAlertsTheOwnerOnce() {
        Roster roster = published();
        RosterSwap call = openCall(roster);

        assertThat(call.targetId()).isNull();
        assertThat(swaps.find(call.id())).contains(call);
        assertThat(swaps.invitees(call.id()))
                .as("그날 쉬는 사람 모두 — 물을 때의 후보를 그대로")
                .extracting(SwapInvitee::userId)
                .containsExactlyInAnyOrder(owner, seoyeon, junho);
        assertThat(swaps.invitees(List.of(call.id(), UUID.randomUUID()))).containsOnlyKeys(call.id());

        assertThat(swaps.decline(call.id(), junho, NOW)).isTrue();
        assertThat(swaps.decline(call.id(), junho, NOW)).as("한 번만").isFalse();
        assertThat(swaps.decline(call.id(), minji, NOW)).as("물은 사람이 아니다").isFalse();
        assertThat(swaps.invitees(call.id()))
                .filteredOn(invitee -> invitee.userId().equals(junho))
                .singleElement()
                .isEqualTo(new SwapInvitee(junho, SwapInvitee.Answer.DECLINED, NOW));
        assertThat(swaps.alertOwner(call.id(), NOW)).as("열린 요청에는 알릴 수 없다").isFalse();
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE roster_swaps SET owner_alerted_at = now() WHERE id = ?", call.id()))
                .as("DB도 막는다")
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(swaps.replace(call.closed(SwapStatus.DECLINED, null, NOW), SwapStatus.PENDING_ACCEPT))
                .isTrue();

        assertThat(swaps.take(call.id(), seoyeon, NOW)).as("닫힌 요청은 맡을 수 없다").isFalse();
        assertThat(swaps.alertOwner(call.id(), NOW.plusSeconds(60))).isTrue();
        assertThat(swaps.alertOwner(call.id(), NOW.plusSeconds(120))).isFalse();
        assertThat(swaps.find(call.id()).orElseThrow().ownerAlertedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    @Test
    void concurrentTakesLetOnlyOneInviteeWin() throws Exception {
        Roster roster = published();
        RosterSwap call = openCall(roster);

        List<Object> takes = together(List.of(
                () -> answer.accept(seoyeon, call.id()),
                () -> answer.accept(junho, call.id()),
                () -> answer.accept(owner, call.id())));

        assertThat(takes).filteredOn(RosterSwap.class::isInstance).hasSize(1);
        assertThat(takes)
                .filteredOn(RosterSwapStateException.class::isInstance)
                .hasSize(2)
                .allSatisfy(refused -> assertThat(((RosterSwapStateException) refused).reason())
                        .isEqualTo(RosterSwapStateException.Reason.TAKEN));
        RosterSwap won = (RosterSwap)
                takes.stream().filter(RosterSwap.class::isInstance).findFirst().orElseThrow();
        assertThat(swaps.find(call.id()).orElseThrow().targetId()).isEqualTo(won.targetId());
        assertThat(swaps.take(call.id(), minji, NOW)).as("조건부 쓰기 — 이미 맡았다").isFalse();
    }

    @Test
    void concurrentLastDeclinesCloseTheCallOnceAndATakeRacingADeclineStillTakes() throws Exception {
        Roster roster = published();
        RosterSwap call = openCall(roster);
        answer.decline(owner, call.id());

        List<Object> declines =
                together(List.of(() -> answer.decline(seoyeon, call.id()), () -> answer.decline(junho, call.id())));

        assertThat(declines).allMatch(RosterSwap.class::isInstance);
        assertThat(declines)
                .extracting(outcome -> ((RosterSwap) outcome).status())
                .as("마지막 답 하나만 닫는다")
                .containsExactlyInAnyOrder(SwapStatus.PENDING_ACCEPT, SwapStatus.DECLINED);
        assertThat(swaps.find(call.id()).orElseThrow().status()).isEqualTo(SwapStatus.DECLINED);
        assertThat(swaps.invitees(call.id())).allMatch(SwapInvitee::declined);

        List<Object> alerts =
                together(List.of(() -> answer.alertOwner(minji, call.id()), () -> answer.alertOwner(minji, call.id())));

        assertThat(alerts).filteredOn(RosterSwap.class::isInstance).hasSize(1);
        assertThat(alerts)
                .filteredOn(RosterSwapStateException.class::isInstance)
                .hasSize(1);

        RosterSwap again = openCall(roster);
        answer.decline(owner, again.id());
        List<Object> raced =
                together(List.of(() -> answer.accept(junho, again.id()), () -> answer.decline(seoyeon, again.id())));

        RosterSwap after = swaps.find(again.id()).orElseThrow();
        assertThat(raced).filteredOn(RosterSwap.class::isInstance).isNotEmpty();
        assertThat(after.status())
                .as("어려워요가 먼저면 준호가 남아 있어 닫지 않고, 맡기가 먼저면 늦은 어려워요는 TAKEN")
                .isEqualTo(SwapStatus.PENDING_APPROVAL);
        assertThat(after.targetId()).isEqualTo(junho);
    }

    /**
     * 마감 정기 작업 — 마감이 지난 열린 요청이 있는 살아 있는 근무표만 id 차례로 찾고, 두 대가 같이 돌아도(SKIP LOCKED + 조건부 쓰기) 한 번만 닫는다.
     * 닫으면 걸린 칸의 "열린 요청" 표시도 내린다.
     */
    @Test
    void theDeadlineJobFindsLiveRostersAndClosesEachRequestOnceEvenWhenTwoRunsRace() throws Exception {
        Roster first = published();
        Roster second = published();
        Roster deleted = published();
        RosterSwap swap = request.request(
                minji, first.id(), new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null));
        RosterSwap other = request.request(
                minji,
                second.id(),
                new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null));
        request.request(
                minji,
                deleted.id(),
                new RequestRosterSwap.NewSwap(SwapKind.GIVE, DEC_12, OPEN, junho, null, null, null));
        jdbc.update("UPDATE rosters SET deleted_at = now() WHERE id = ?", deleted.id());
        Instant deadline = swap.deadline();
        List<UUID> live = List.of(first.id(), second.id()).stream().sorted().toList();

        assertThat(swaps.rostersWithExpiredSwaps(deadline.minusSeconds(1), null, 10))
                .isEmpty();
        assertThat(swaps.rostersWithExpiredSwaps(deadline, null, 10))
                .as("지운 근무표는 없다")
                .containsExactlyElementsOf(live);
        assertThat(swaps.rostersWithExpiredSwaps(deadline, null, 1)).containsExactly(live.getFirst());
        assertThat(swaps.rostersWithExpiredSwaps(deadline, live.getFirst(), 10)).containsExactly(live.getLast());

        List<String> closed = Collections.synchronizedList(new ArrayList<>());
        RosterSwapEvents events = new RosterSwapEvents() {
            @Override
            public void closed(Roster roster, RosterSwap swap, UUID by) {
                closed.add(swap.id() + ":" + swap.status());
            }
        };
        Clock atDeadline = Clock.fixed(deadline, ZoneOffset.UTC);
        ExpireRosterSwaps one = new ExpireRosterSwaps(rosters, swaps, events, atDeadline);
        ExpireRosterSwaps another = new ExpireRosterSwaps(rosters, swaps, events, atDeadline);

        List<Object> runs = together(List.of(() -> one.expireDue(1), () -> another.expireDue(1)));
        int again = one.expireDue(10);

        assertThat(runs.stream().mapToInt(Integer.class::cast).sum()).isEqualTo(2);
        assertThat(again).isZero();
        assertThat(closed).containsExactlyInAnyOrder(swap.id() + ":EXPIRED", other.id() + ":EXPIRED");
        assertThat(swaps.find(swap.id()).orElseThrow().status()).isEqualTo(SwapStatus.EXPIRED);
        assertThat(openSwapBreaches()).isZero();
        assertThat(swaps.rostersWithExpiredSwaps(deadline, null, 10)).isEmpty();
    }

    /** 물을 사람이 없는 근무의 모임장 알림 — 한 사람의 한 근무에 한 줄, 동시에 눌러도 한 번만 적힌다. */
    @Test
    void theOwnerAlertForAShiftWithoutARequestIsWrittenOnce() throws Exception {
        Roster roster = published();
        CellKey cell = new CellKey(minji, DEC_12, OPEN);

        assertThat(swaps.ownerAlertedAt(roster.id(), cell)).isEmpty();
        List<Object> marks = together(List.of(
                () -> swaps.markOwnerAlerted(roster.id(), cell, NOW),
                () -> swaps.markOwnerAlerted(roster.id(), cell, NOW.plusSeconds(1))));

        assertThat(marks).filteredOn(Boolean.TRUE::equals).hasSize(1);
        assertThat(swaps.markOwnerAlerted(roster.id(), cell, NOW.plusSeconds(60)))
                .isFalse();
        assertThat(swaps.ownerAlertedAt(roster.id(), cell)).get().isIn(NOW, NOW.plusSeconds(1));
        assertThat(swaps.ownerAlertedAt(roster.id(), new CellKey(minji, DEC_12, "close")))
                .as("다른 근무는 따로다")
                .isEmpty();
    }

    /** 12월 근무표 — 민지 12일 오픈, 서연 1일 오픈. 서울 시간대로 revision 1을 게시했다(다듬기는 revision 2). */
    private Roster published() {
        Roster roster = Roster.create(
                teamId,
                owner,
                "12월 근무표",
                DEC_1,
                LocalDate.of(2026, 12, 31),
                RosterMode.DIRECT,
                null,
                RosterFixtures.cafe(),
                null,
                new RosterLimits(20, 1240, 62),
                RosterDetails.none(),
                SEOUL,
                NOW);
        rosters.insert(
                roster,
                List.of(
                        new RosterMember(owner, owner, List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(seoyeon, seoyeon, List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(junho, junho, List.of(BARISTA), null, MemberJoin.START)),
                List.of());
        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(minji, DEC_12), new MemberDay(seoyeon, DEC_1)),
                    List.of(
                            RosterAssignment.manual(minji, DEC_12, OPEN, BARISTA),
                            RosterAssignment.manual(seoyeon, DEC_1, OPEN, BARISTA)),
                    NOW);
            locked.publish(1, SEOUL, Map.of(), List.of(), NOW);
            return true;
        });
        return rosters.find(roster.id()).orElseThrow();
    }

    /** 민지가 12일 오픈의 대신할 사람을 찾는다 — 그날 쉬는 모임장·서연·준호에게 묻는다. */
    private RosterSwap openCall(Roster roster) {
        return request.request(
                minji,
                roster.id(),
                new RequestRosterSwap.NewSwap(SwapKind.OPEN_CALL, DEC_12, OPEN, null, null, null, "몸이 안 좋아요"));
    }

    private RosterSwap give(Roster roster, UUID from, UUID to) {
        return RosterSwap.create(
                roster.id(),
                SwapKind.GIVE,
                from,
                to,
                null,
                NOW.plusSeconds(3600),
                true,
                List.of(new SwapCell(SwapCell.Side.FROM, from, DEC_12, OPEN, BARISTA)),
                NOW);
    }

    private static List<Object> together(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        return task.call();
                    } catch (RuntimeException e) {
                        return e;
                    }
                }));
            }
            start.countDown();
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> future : futures) {
                outcomes.add(future.get());
            }
            return outcomes;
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
