package com.jaeychoi.omnime.infrastructure.persistence.roster;

import static com.jaeychoi.omnime.domain.roster.RosterFixtures.BARISTA;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CASHIER;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.CLOSE;
import static com.jaeychoi.omnime.domain.roster.RosterFixtures.OPEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.LeftReason;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.MemberDay;
import com.jaeychoi.omnime.domain.roster.MemberJoin;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.MemberInput;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.rules.Demand;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.rules.RuleBook;
import com.jaeychoi.omnime.domain.roster.rules.ShiftType;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 근무 규칙·근무표를 실제 Postgres에 건다 — jsonb 덩어리의 왕복, 잠근 이름, text[] 포지션, revision으로 갈린 칸, 지움 표시, 그리고
 * <b>마지막 멤버 자리에 여럿이 동시에 와도 상한을 넘지 않는지</b>(근무표 행 잠금).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcRostersTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");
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
    private JdbcRosterTemplates templates;
    private UUID teamId;
    private UUID owner;

    @BeforeEach
    void setUp() {
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        rosters = new JdbcRosters(named, new TransactionTemplate(transactionManager), cipher);
        templates = new JdbcRosterTemplates(named, cipher);
        teamId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                teamId,
                cipher.seal("카페팀"));
        owner = user();
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "TRUE");
        users.forEach(id -> jdbc.update("DELETE FROM users WHERE id = ?", id));
    }

    @Test
    void roundTripsATemplateWithItsRuleBookAndLocksTheName() {
        UUID haeun = user();
        UUID seoyeon = user();
        RuleBook body = RosterFixtures.cafe(
                null, List.of(new Pair(PairKind.TOGETHER, haeun, seoyeon, DEC_1, DEC_1.plusDays(13), true)));
        RosterTemplate template = RosterTemplate.create(teamId, owner, "카페 기본", body, NOW);

        templates.insert(template);

        assertThat(templates.find(teamId, template.id())).contains(template);
        assertThat(templates.find(UUID.randomUUID(), template.id())).isEmpty();
        byte[] raw =
                jdbc.queryForObject("SELECT name_enc FROM roster_templates WHERE id = ?", byte[].class, template.id());
        assertThat(new String(raw, StandardCharsets.UTF_8)).doesNotContain("카페 기본");
        assertThat(jdbc.queryForObject(
                        "SELECT body->>'version' FROM roster_templates WHERE id = ?", String.class, template.id()))
                .isEqualTo("1");
    }

    @Test
    void roundTripsARuleBookWithoutPositions() {
        ShiftType day = ShiftType.of("day", "근무", "D", LocalTime.of(9, 0), LocalTime.of(18, 0), 60, null, null);
        RuleBook body =
                RuleBook.of(List.of(), List.of(day), List.of(new Demand("day", null, 2, 1)), null, List.of(), null);
        RosterTemplate template = RosterTemplate.create(teamId, owner, "단순", body, NOW);

        templates.insert(template);

        assertThat(templates.find(teamId, template.id()).orElseThrow().body()).isEqualTo(body);
    }

    @Test
    void updatesAndSoftDeletesATemplate() {
        RosterTemplate template = RosterTemplate.create(teamId, owner, "카페 기본", RosterFixtures.cafe(), NOW);
        templates.insert(template);
        RosterTemplate edited =
                template.edited("연말 성수기", RosterFixtures.cafe(List.of(), List.of()), NOW.plusSeconds(60));

        assertThat(templates.update(edited)).isTrue();
        assertThat(templates.listByTeam(teamId)).containsExactly(edited);

        assertThat(templates.softDelete(teamId, template.id(), NOW.plusSeconds(120)))
                .isTrue();
        assertThat(templates.softDelete(teamId, template.id(), NOW.plusSeconds(180)))
                .isFalse();
        assertThat(templates.update(edited)).isFalse();
        assertThat(templates.listByTeam(teamId)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_templates WHERE id = ?", Integer.class, template.id()))
                .as("지움 표시만 한다")
                .isEqualTo(1);
    }

    @Test
    void roundTripsARosterWithMembersAndDayDemands() {
        UUID minji = user();
        UUID seoyeon = user();
        Roster roster = roster(RosterMode.DIRECT, null);
        List<RosterMember> members = List.of(
                new RosterMember(minji, minji, List.of(BARISTA, CASHIER), 3, MemberJoin.START),
                new RosterMember(seoyeon, seoyeon, List.of(), null, MemberJoin.START));
        List<DayDemand> demands = List.of(new DayDemand(DEC_1.plusDays(23), OPEN, BARISTA, 0));

        rosters.insert(roster, members, demands);

        RosterSnapshot snapshot = rosters.snapshot(roster.id()).orElseThrow();
        assertThat(snapshot.roster()).isEqualTo(roster);
        assertThat(snapshot.members()).containsExactlyInAnyOrderElementsOf(members);
        assertThat(snapshot.dayDemands()).containsExactlyElementsOf(demands);
        assertThat(snapshot.assignments()).isEmpty();
        assertThat(rosters.listByTeam(teamId)).singleElement().satisfies(summary -> assertThat(summary.memberCount())
                .isEqualTo(2));
    }

    /** 근무표의 짝은 근무 멤버 번호로 든다 — 짝을 바꾸고, 게시 전에 멤버를 빼면 외래 키가 그 사람이 든 짝을 함께 지운다. */
    @Test
    void roundTripsMemberPairsAndDropsThoseOfARemovedMember() {
        UUID minji = user();
        UUID seoyeon = user();
        UUID doyun = user();
        List<RosterMember> members = List.of(
                RosterMember.newAccount(minji, List.of(BARISTA), null, MemberJoin.START),
                RosterMember.newAccount(seoyeon, List.of(BARISTA), null, MemberJoin.START),
                RosterMember.newAccount(doyun, List.of(BARISTA), null, MemberJoin.START));
        UUID m = members.get(0).memberId();
        UUID s = members.get(1).memberId();
        UUID d = members.get(2).memberId();
        List<Pair> pairs = List.of(
                new Pair(PairKind.TOGETHER, m, s, DEC_1, DEC_1.plusDays(6), true),
                new Pair(PairKind.APART, s, d, null, null, false));
        Roster roster = roster(RosterMode.DIRECT, null);
        roster = roster.withRules(roster.rules().withPairs(pairs));

        rosters.insert(roster, members, List.of());

        assertThat(rosters.snapshot(roster.id()).orElseThrow().roster().rules().pairs())
                .containsExactlyElementsOf(pairs);

        rosters.locked(roster.id(), locked -> {
            locked.replacePairs(List.of(pairs.get(1), new Pair(PairKind.APART, d, m, null, null, true)), NOW);
            return true;
        });
        rosters.locked(roster.id(), locked -> {
            locked.removeMember(m, 1, NOW);
            return true;
        });

        assertThat(rosters.snapshot(roster.id()).orElseThrow().roster().rules().pairs())
                .containsExactly(pairs.get(1));
        assertThat(jdbc.queryForObject(
                        "SELECT sort_order FROM roster_pairs WHERE roster_id = ?", Integer.class, roster.id()))
                .as("남은 짝의 차례는 바꾼 목록의 차례 그대로")
                .isZero();
    }

    /**
     * 임시 멤버(임시 멤버 서버 2)는 회원 줄 대신 임시 멤버 줄(이름)을 든다 — 이름을 고치고, 게시된 근무표에서 빼면 모임장이 뺀 줄(REMOVED)로 읽히고,
     * 게시 전에 빼면 이름 줄과 짝이 함께 사라진다. 같은 근무표의 같은 이름은 DB가 막는다.
     */
    @Test
    void roundTripsGuestsWithTheirNamePairsAndLeftRows() {
        UUID minji = user();
        RosterMember member = RosterMember.newAccount(minji, List.of(BARISTA), null, MemberJoin.START);
        RosterMember yujin = RosterMember.newGuest("유진", List.of(BARISTA, CASHIER), 3, MemberJoin.START);
        RosterMember daeun = RosterMember.newGuest("다은", List.of(), null, MemberJoin.START);
        Pair together = new Pair(PairKind.TOGETHER, yujin.memberId(), member.memberId(), null, null, true);
        Pair apart = new Pair(PairKind.APART, daeun.memberId(), yujin.memberId(), null, null, false);
        Roster blank = roster(RosterMode.DIRECT, null);
        Roster roster = blank.withRules(blank.rules().withPairs(List.of(together, apart)));

        rosters.insert(roster, List.of(member, yujin, daeun), List.of());

        RosterSnapshot snapshot = rosters.snapshot(roster.id()).orElseThrow();
        assertThat(snapshot.members()).containsExactlyInAnyOrder(member, yujin, daeun);
        assertThat(snapshot.roster().rules().pairs()).containsExactly(together, apart);
        assertThat(rosters.listByTeam(teamId)).singleElement().satisfies(summary -> assertThat(summary.memberCount())
                .as("임시 멤버도 근무할 멤버 수에 든다")
                .isEqualTo(3));
        assertThat(rosters.rostersWithMember(teamId, minji)).containsExactly(roster.id());

        rosters.locked(roster.id(), locked -> {
            locked.saveMember(yujin.renamed("김유진"), NOW);
            locked.removeMember(daeun.memberId(), 1, NOW);
            return true;
        });
        assertThat(rosters.snapshot(roster.id()).orElseThrow().guests())
                .singleElement()
                .satisfies(guest -> assertThat(guest.guestName()).isEqualTo("김유진"));
        assertThat(rosters.snapshot(roster.id()).orElseThrow().roster().rules().pairs())
                .containsExactly(together);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_member_guests WHERE roster_id = ?", Long.class, roster.id()))
                .isEqualTo(1);
        assertThatThrownBy(() -> rosters.locked(roster.id(), locked -> {
                    locked.saveMember(RosterMember.newGuest("김유진", List.of(), null, MemberJoin.START), NOW);
                    return true;
                }))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

        rosters.locked(roster.id(), locked -> {
            locked.markLeft(yujin.memberId(), 1, DEC_1, com.jaeychoi.omnime.domain.roster.LeftReason.REMOVED, NOW);
            return true;
        });
        RosterMember left = rosters.snapshot(roster.id())
                .orElseThrow()
                .member(yujin.memberId())
                .orElseThrow();
        assertThat(left.left()).isTrue();
        assertThat(left.removed()).as("임시 멤버는 모임을 떠날 일이 없다 — 빠진 줄이면 모임장이 뺀 것").isTrue();
        assertThat(left.guestName()).isEqualTo("김유진");
    }

    /**
     * 회원으로 전환(임시 멤버 서버 3)은 곁 표 줄만 바꾼다 — 임시 멤버 줄이 사라지고 같은 근무 멤버 번호의 회원 줄이 든다. 칸은 그대로 그 회원의 것으로
     * 읽히고, 어김 칸에는 조건 어김 표시가, 게시본의 앞으로 칸에는 일정이 이어진다. 점검(L2)의 "근무 멤버는 한 종류"는 0줄 그대로다.
     */
    @Test
    void convertingAGuestSwapsOnlyTheSideRowAndKeepsTheCells() {
        UUID minji = user();
        UUID kim = user();
        RosterMember member = RosterMember.newAccount(minji, List.of(BARISTA), null, MemberJoin.START);
        RosterMember yujin = RosterMember.newGuest("유진", List.of(BARISTA), 3, MemberJoin.START);
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(roster, List.of(member, yujin), List.of());
        RosterAssignment first = RosterAssignment.manual(yujin.memberId(), DEC_1, OPEN, BARISTA);
        RosterAssignment second = RosterAssignment.manual(yujin.memberId(), DEC_1.plusDays(1), OPEN, BARISTA);
        java.time.ZoneId seoul = java.time.ZoneId.of("Asia/Seoul");
        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(yujin.memberId(), DEC_1), new MemberDay(yujin.memberId(), DEC_1.plusDays(1))),
                    List.of(first, second),
                    NOW);
            locked.publish(1, seoul, java.util.Map.of(), List.of(), NOW);
            return true;
        });
        UUID schedule = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, timezone) VALUES (?, ?, ?, now(), 'Asia/Seoul')",
                schedule,
                kim,
                new byte[] {1});

        rosters.locked(roster.id(), locked -> {
            locked.convertGuest(yujin.memberId(), kim, NOW);
            locked.markForced(2, List.of(first.key()), NOW);
            locked.markForced(1, List.of(first.key()), NOW);
            locked.linkSchedules(java.util.Map.of(second.key(), schedule), NOW);
            return true;
        });

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_member_guests WHERE roster_id = ?", Long.class, roster.id()))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT user_id FROM roster_member_accounts WHERE roster_id = ? AND member_id = ?",
                        UUID.class,
                        roster.id(),
                        yujin.memberId()))
                .isEqualTo(kim);
        RosterSnapshot draft = rosters.snapshot(roster.id()).orElseThrow();
        assertThat(draft.memberOf(kim)).hasValueSatisfying(converted -> {
            assertThat(converted.memberId()).as("근무 멤버 번호는 그대로").isEqualTo(yujin.memberId());
            assertThat(converted.guestName()).isNull();
            assertThat(converted.positionIds()).containsExactly(BARISTA);
            assertThat(converted.weeklyMaxDays()).isEqualTo(3);
        });
        assertThat(draft.guests()).isEmpty();
        assertThat(draft.assignments())
                .as("칸은 그대로 — 어김 칸에만 조건 어김 표시")
                .containsExactlyInAnyOrder(first.withForced(true), second);
        List<LinkedCell> published =
                rosters.locked(roster.id(), locked -> locked.linkedCells(1)).orElseThrow();
        assertThat(published).extracting(LinkedCell::cell).containsExactlyInAnyOrder(first.withForced(true), second);
        assertThat(published)
                .filteredOn(linked -> linked.cell().key().equals(second.key()))
                .singleElement()
                .satisfies(linked -> assertThat(linked.scheduleId()).isEqualTo(schedule));
        assertThat(rosters.rostersWithMember(teamId, kim)).containsExactly(roster.id());
        com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks.Check oneKind =
                com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks.all().stream()
                        .filter(found -> found.name().equals("roster_member_has_one_kind"))
                        .findFirst()
                        .orElseThrow();
        assertThat(jdbc.queryForObject(oneKind.countSql(), Long.class))
                .as("근무 멤버는 회원·임시 중 하나")
                .isZero();
    }

    @Test
    void roundTripsDetailsLeftMembersForcedCellsAndPublishedNeighbours() {
        UUID minji = user();
        UUID seoyeon = user();
        Roster first = roster(RosterMode.DIRECT, null);
        rosters.insert(
                first,
                List.of(
                        new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(seoyeon, seoyeon, List.of(BARISTA), null, MemberJoin.START)),
                List.of());
        com.jaeychoi.omnime.domain.roster.RosterDetails details =
                new com.jaeychoi.omnime.domain.roster.RosterDetails("성수점", "앞치마", List.of(60, -420));
        rosters.locked(first.id(), locked -> {
            locked.updateTitleAndDetails("12월 홀", details, NOW);
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(minji, DEC_1), new MemberDay(seoyeon, DEC_1.plusDays(9))),
                    List.of(
                            RosterAssignment.manual(minji, DEC_1, OPEN, BARISTA).withForced(true),
                            RosterAssignment.manual(seoyeon, DEC_1.plusDays(9), OPEN, BARISTA)),
                    NOW);
            locked.publish(
                    1, java.time.ZoneId.of("Asia/Seoul"), java.util.Map.of(), details.reminderMinutesBefore(), NOW);
            locked.markMembersPublished(1);
            return true;
        });

        Roster read = rosters.find(first.id()).orElseThrow();
        assertThat(read.title()).isEqualTo("12월 홀");
        assertThat(read.details()).isEqualTo(details);
        assertThat(read.appliedReminders()).containsExactly(60, -420);
        assertThat(read.remindersChangedSincePublish()).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT location_enc IS NOT NULL AND location_enc <> convert_to('성수점', 'UTF8') FROM rosters"
                                + " WHERE id = ?",
                        Boolean.class,
                        first.id()))
                .as("장소는 잠가 둔다")
                .isTrue();
        RosterSnapshot draft = rosters.snapshot(first.id()).orElseThrow();
        assertThat(draft.assignments())
                .as("다음 다듬기 revision으로 옮긴 칸도 조건 무시 표시를 든다")
                .filteredOn(cell -> cell.memberId().equals(minji))
                .singleElement()
                .satisfies(cell -> assertThat(cell.forced()).isTrue());

        Roster second = roster(RosterMode.DIRECT, null);
        rosters.insert(
                second, List.of(new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START)), List.of());
        com.jaeychoi.omnime.domain.roster.PublishedNeighbours.Accounts around =
                rosters.neighbours(teamId, second.id(), DEC_1.minusDays(7), DEC_1.plusDays(40));
        assertThat(around.shifts())
                .as("이웃은 회원 번호로 읽는다")
                .filteredOn(shift -> shift.userId().equals(minji))
                .singleElement()
                .satisfies(shift -> {
                    assertThat(shift.date()).isEqualTo(DEC_1);
                    assertThat(shift.shift().id()).isEqualTo(OPEN);
                });
        assertThat(around.covered().get(minji)).contains(DEC_1, DEC_1.plusDays(30));
        assertThat(rosters.neighbours(teamId, first.id(), DEC_1, DEC_1.plusDays(30))
                        .shifts())
                .as("다듬는 중인 근무표는 이웃이 아니다")
                .isEmpty();

        int emptied = rosters.locked(
                        first.id(), locked -> locked.markLeft(seoyeon, 2, DEC_1.plusDays(5), LeftReason.REMOVED, NOW))
                .orElseThrow();
        assertThat(emptied).isEqualTo(1);
        RosterMember removed = rowOf(first, seoyeon);
        assertThat(removed.left()).isTrue();
        assertThat(removed.leftReason()).isEqualTo(LeftReason.REMOVED);
        // 모임을 떠나면 모임 멤버 줄이 빠진 줄이 된다 — 근무표 멤버의 까닭은 그 줄에서 읽는다(재설계 PR-D). 근무표 쪽은 적을 것이 없다.
        jdbc.update(
                "UPDATE team_members SET left_at = now(), left_reason = 'LEFT' WHERE team_id = ? AND user_id = ?",
                teamId,
                seoyeon);
        rosters.locked(first.id(), locked -> {
            locked.markRemovedRowTeamLeft(seoyeon);
            return true;
        });
        assertThat(rowOf(first, seoyeon)).as("뺀 뒤 모임을 떠나면 까닭만 바뀐다 — 떠난 때는 그대로").satisfies(member -> {
            assertThat(member.leftReason()).isEqualTo(LeftReason.TEAM_LEFT);
            assertThat(member.leftAt()).isEqualTo(removed.leftAt());
        });
        assertThat(rosters.rostersWithMember(teamId, seoyeon)).isEmpty();
        assertThat(rosters.rostersWithMember(teamId, minji)).containsExactlyInAnyOrder(first.id(), second.id());
        assertThat(rosters.neighbours(teamId, second.id(), DEC_1, DEC_1.plusDays(30)).shifts().stream()
                        .filter(shift -> shift.userId().equals(seoyeon))
                        .toList())
                .as("떠난 멤버의 칸은 이웃으로 세지 않는다")
                .isEmpty();

        rosters.locked(first.id(), locked -> {
            locked.saveMember(new RosterMember(seoyeon, seoyeon, List.of(BARISTA), null, MemberJoin.ADDED_LATER), NOW);
            return true;
        });
        assertThat(rosters.snapshot(first.id()).orElseThrow().members())
                .filteredOn(member -> member.accountId().equals(seoyeon))
                .singleElement()
                .satisfies(member -> {
                    assertThat(member.left()).isFalse();
                    assertThat(member.leftReason()).as("되살리면 까닭도 비운다").isNull();
                });
        assertThat(rosters.locked(first.id(), locked -> locked.markMembersPublished(2))
                        .orElseThrow())
                .as("되살린 멤버는 다시 처음 든 멤버다")
                .containsExactly(seoyeon);
    }

    /** 빠진 칸이 가리키던 일정을 다시 이어 게시하면 새 칸을 넣지 않고 그 빠진 칸을 되살린다 — 일정 하나는 칸 하나다. */
    @Test
    void republishingARetiredCellsScheduleRevivesThatCell() {
        UUID minji = user();
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(
                roster, List.of(new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START)), List.of());
        UUID kept = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedules (id, user_id, title_enc, start_at, timezone) VALUES (?, ?, ?, now(), 'Asia/Seoul')",
                kept,
                minji,
                new byte[] {1});
        RosterAssignment cell = RosterAssignment.manual(minji, DEC_1, OPEN, BARISTA);
        MemberDay day = new MemberDay(minji, DEC_1);
        java.time.ZoneId seoul = java.time.ZoneId.of("Asia/Seoul");
        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(1, List.of(day), List.of(cell), NOW);
            locked.publish(1, seoul, java.util.Map.of(cell.key(), kept), List.of(), NOW);
            locked.replaceDays(2, List.of(day), List.of(), NOW);
            locked.publish(2, seoul, java.util.Map.of(), List.of(), NOW);
            return true;
        });
        assertThat(rosters.locked(roster.id(), LockedRoster::retiredSchedules).orElseThrow())
                .containsExactly(java.util.Map.entry(cell.key(), kept));

        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(3, List.of(day), List.of(cell), NOW);
            locked.publish(3, seoul, java.util.Map.of(cell.key(), kept), List.of(), NOW);
            return true;
        });

        assertThat(jdbc.queryForList(
                        "SELECT schedule_id, retired_at IS NULL AS live FROM roster_cells WHERE roster_id = ?",
                        roster.id()))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.get("schedule_id")).isEqualTo(kept);
                    assertThat(row.get("live")).isEqualTo(true);
                });
        assertThat(rosters.locked(roster.id(), LockedRoster::retiredSchedules).orElseThrow())
                .isEmpty();
    }

    private RosterMember rowOf(Roster roster, UUID userId) {
        return rosters.snapshot(roster.id()).orElseThrow().members().stream()
                .filter(member -> member.accountId().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void keepsARequestDeadlineOnlyForRequestRosters() {
        Roster requests = roster(RosterMode.REQUESTS, NOW.plusSeconds(86_400));
        rosters.insert(requests, List.of(), List.of());

        assertThat(rosters.find(requests.id()).orElseThrow().requestDeadline()).isEqualTo(NOW.plusSeconds(86_400));
        assertThatThrownBy(() -> jdbc.update("UPDATE rosters SET mode = 'DIRECT' WHERE id = ?", requests.id()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void replacesDaysInTheDraftOnlyAndCountsEachDraftChange() {
        UUID minji = user();
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(
                roster, List.of(new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START)), List.of());
        assertThat(rosters.locked(roster.id(), locked -> locked.linkedCells(0)).orElseThrow())
                .as("게시 전의 게시본(0)은 빈 판이다 — 게시 전 근무표의 바로 고치기가 409로 끝나기 전에 읽는다")
                .isEmpty();
        jdbc.update(
                """
                INSERT INTO roster_cells (id, roster_id, member_id, work_date, shift_type_id, position_id, origin,
                                          created_at, updated_at)
                SELECT ?, r.id, ?, ?, st.id, p.id, 'MANUAL', now(), now()
                  FROM rosters r
                  JOIN shift_types st ON st.roster_id = r.id AND st.rule_id = 'open'
                  JOIN roster_positions p ON p.roster_id = r.id AND p.rule_id = 'barista'
                 WHERE r.id = ?
                """,
                UUID.randomUUID(),
                minji,
                DEC_1,
                roster.id());

        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(minji, DEC_1)),
                    List.of(RosterAssignment.manual(minji, DEC_1, OPEN, BARISTA)),
                    NOW);
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(minji, DEC_1)),
                    List.of(RosterAssignment.manual(minji, DEC_1, CLOSE, BARISTA)
                            .withWaived(true)),
                    NOW);
            locked.replaceDays(1, List.of(), List.of(), NOW);
            return true;
        });

        RosterSnapshot draft = rosters.snapshot(roster.id()).orElseThrow();
        assertThat(draft.assignments())
                .containsExactly(new RosterAssignment(minji, DEC_1, CLOSE, BARISTA, AssignmentOrigin.MANUAL, true));
        assertThat(draft.roster().draftVersion())
                .as("다듬기를 바꾼 두 번만 센다 — 아무것도 바꾸지 않은 쓰기는 세지 않는다")
                .isEqualTo(2);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM roster_cells WHERE roster_id = ?", Integer.class, roster.id()))
                .as("게시본의 칸은 그대로")
                .isEqualTo(1);
        assertThatThrownBy(() -> rosters.locked(roster.id(), locked -> {
                    locked.replaceDays(2, List.of(), List.of(), NOW);
                    return true;
                }))
                .as("다듬기가 아닌 차수에는 쓰지 않는다")
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void waivesRemovesMembersReplacesDemandAndChangesStatusUnderTheLock() {
        UUID minji = user();
        UUID doyun = user();
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(
                roster,
                List.of(
                        new RosterMember(minji, minji, List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(doyun, doyun, List.of(BARISTA), null, MemberJoin.START)),
                List.of(new DayDemand(DEC_1, OPEN, BARISTA, 3)));
        rosters.locked(roster.id(), locked -> {
            locked.replaceDays(
                    1,
                    List.of(new MemberDay(minji, DEC_1), new MemberDay(doyun, DEC_1)),
                    List.of(
                            RosterAssignment.manual(minji, DEC_1, OPEN, BARISTA),
                            RosterAssignment.manual(doyun, DEC_1, OPEN, BARISTA)),
                    NOW);
            return true;
        });

        int waived = rosters.locked(roster.id(), locked -> {
                    int changed = locked.setWaived(
                            1, List.of(new CellKey(minji, DEC_1, OPEN), new CellKey(minji, DEC_1, CLOSE)), true, NOW);
                    locked.removeMember(doyun, 1, NOW);
                    locked.replaceDayDemand(DEC_1, List.of(new DayDemand(DEC_1, CLOSE, CASHIER, 0)), NOW);
                    locked.updateStatus(RosterStatus.EDITING, NOW.plusSeconds(5));
                    return changed;
                })
                .orElseThrow();

        RosterSnapshot snapshot = rosters.snapshot(roster.id()).orElseThrow();
        assertThat(waived).isEqualTo(1);
        assertThat(snapshot.assignments()).singleElement().satisfies(cell -> {
            assertThat(cell.memberId()).isEqualTo(minji);
            assertThat(cell.waived()).isTrue();
        });
        assertThat(snapshot.members()).extracting(RosterMember::memberId).containsExactly(minji);
        assertThat(snapshot.dayDemands()).containsExactly(new DayDemand(DEC_1, CLOSE, CASHIER, 0));
        assertThat(snapshot.roster().status()).isEqualTo(RosterStatus.EDITING);
        assertThat(snapshot.roster().updatedAt()).isEqualTo(NOW.plusSeconds(5));
    }

    @Test
    void aDeletedRosterIsGoneEverywhereButItsRowStays() {
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(roster, List.of(), List.of());

        rosters.locked(roster.id(), locked -> {
            locked.softDelete(NOW);
            return true;
        });

        assertThat(rosters.find(roster.id())).isEmpty();
        assertThat(rosters.snapshot(roster.id())).isEmpty();
        assertThat(rosters.listByTeam(teamId)).isEmpty();
        assertThat(rosters.locked(roster.id(), locked -> true)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rosters WHERE id = ?", Integer.class, roster.id()))
                .isEqualTo(1);
    }

    /** 자리 3개에 둘이 있고 여섯 사람이 한꺼번에 들어오면 한 명만 들어간다. */
    @Test
    void letsOnlyOneOfManyConcurrentAddsTakeTheLastSeat() throws Exception {
        List<UUID> people = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            people.add(user());
        }
        Set<UUID> everyone = new HashSet<>(people);
        everyone.add(owner);
        FixedRosterTeams teams = new FixedRosterTeams().team(teamId, owner, everyone);
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(
                roster,
                List.of(
                        new RosterMember(people.get(0), people.get(0), List.of(BARISTA), null, MemberJoin.START),
                        new RosterMember(people.get(1), people.get(1), List.of(BARISTA), null, MemberJoin.START)),
                List.of());
        EditRosterMembers edit = new EditRosterMembers(
                rosters,
                new RosterGate(rosters, teams),
                new com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates(),
                new RosterLimits(3, 1240, 62),
                com.jaeychoi.omnime.domain.roster.publish.RosterCalendar.NONE,
                com.jaeychoi.omnime.domain.roster.publish.RosterEvents.NONE,
                new com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps(
                        new JdbcRosterSwaps(
                                new NamedParameterJdbcTemplate(jdbc),
                                new TransactionTemplate(transactionManager),
                                cipher),
                        com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents.NONE),
                Clock.fixed(NOW, ZoneOffset.UTC));

        List<Callable<Object>> adds = people.subList(2, 8).stream()
                .<Callable<Object>>map(
                        person -> () -> edit.put(owner, roster.id(), new MemberInput(person, List.of(BARISTA), null)))
                .toList();
        List<Object> outcomes = together(adds);

        assertThat(outcomes).filteredOn(RosterMember.class::isInstance).hasSize(1);
        assertThat(outcomes)
                .filteredOn(InvalidRosterException.class::isInstance)
                .hasSize(5);
        assertThat(rosters.snapshot(roster.id()).orElseThrow().members()).hasSize(3);
    }

    /** 모임은 지우지 않는다(지움 표시, 재설계 PR-D) — 근무표가 가리키는 동안 모임 행은 지워지지 않는다(RESTRICT, 전에는 함께 사라졌다). */
    @Test
    void staysWhenSomeoneTriesToDeleteItsTeam() {
        Roster roster = roster(RosterMode.DIRECT, null);
        rosters.insert(roster, List.of(RosterMember.newAccount(user(), List.of(), null, MemberJoin.START)), List.of());

        assertThatThrownBy(() -> jdbc.update("DELETE FROM teams WHERE id = ?", teamId))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM rosters WHERE id = ?", Integer.class, roster.id()))
                .isEqualTo(1);
    }

    private Roster roster(RosterMode mode, Instant deadline) {
        return Roster.create(
                teamId,
                owner,
                "12월 근무표",
                DEC_1,
                LocalDate.of(2026, 12, 31),
                mode,
                deadline,
                RosterFixtures.cafe(),
                null,
                new RosterLimits(20, 1240, 62),
                com.jaeychoi.omnime.domain.roster.RosterDetails.none(),
                mode == RosterMode.REQUESTS ? java.time.ZoneId.of("Asia/Seoul") : null,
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

    /** 사람 하나 — 그 모임의 멤버로(근무표 멤버의 빠진 까닭을 모임 멤버 줄에서 읽는다, 재설계 PR-D). */
    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사람-" + id);
        jdbc.update(
                "INSERT INTO team_members (team_id, user_id, role, joined_at) VALUES (?, ?, 'MEMBER', '2000-01-01')",
                teamId,
                id);
        users.add(id);
        return id;
    }
}
