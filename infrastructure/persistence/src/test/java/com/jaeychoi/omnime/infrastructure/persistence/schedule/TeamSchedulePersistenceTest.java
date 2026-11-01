package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.SchedulePeriod;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetQuery;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleTargetView;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.infrastructure.persistence.TeamCleanup;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 모임 일정을 실제 Postgres에서 본다 — 삭제 대기 모임의 일정이 주인의 목록과 멤버의 목록 <b>둘 다</b>에서 빠지는지, 모임 칸이 주인의
 * 고치기에 지워지지 않는지, 응답·회차별 빠짐 기록, 그리고 CHECK와 부분 고유 색인이 가장자리에서 맞는 것을 받고 틀린 것을 거절하는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamSchedulePersistenceTest {

    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-10-05T00:00:00+09:00");
    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private ScheduleJpaRepository scheduleJpaRepository;

    @Autowired
    private ScheduleReminderJpaRepository reminderJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcTeamScheduleRecords records;
    private UUID owner;
    private UUID member;
    private UUID team;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        records = new JdbcTeamScheduleRecords(new NamedParameterJdbcTemplate(jdbc), transactions);
        owner = user("주인");
        member = user("민수");
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
    }

    @AfterEach
    void cleanUp() {
        TeamCleanup.delete(jdbc, "id = ? OR moderated_hidden_at IS NOT NULL", team);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", owner, member);
    }

    /** 숨긴 모임 일정은 주인의 기간·예정·검색·며칠째 목록에서 빠지고, 되살리면 돌아온다. 모임 일정이 아닌 것은 그대로다. */
    @Test
    void leavesHiddenTeamSchedulesOutOfTheOwnersLists() {
        Schedule mine = save(single("내 일정", MONDAY.plusHours(9)));
        Schedule hidden = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));
        Schedule after = save(single("그다음 내 일정", MONDAY.plusDays(3)));
        Schedule counting = teamSchedule(counting(MONDAY.minusDays(99)));
        hide(hidden.id(), counting.id());
        OffsetDateTime anchor = MONDAY.minusDays(1);
        ScheduleSearchCriteria all = new ScheduleSearchCriteria(null, null, SchedulePeriod.UPCOMING);

        assertThat(schedules.findOverlapping(owner, MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(mine.id());
        assertThat(schedules.findFromAnchor(owner, anchor, 10).content())
                .extracting(Schedule::id)
                .containsExactly(mine.id(), after.id());
        CursorPage<Schedule> first = schedules.findFromAnchor(owner, anchor, 1);
        assertThat(schedules
                        .findAfterCursor(owner, ScheduleCursor.decode(first.nextCursor()), 10)
                        .content())
                .extracting(Schedule::id)
                .containsExactly(after.id());
        assertThat(schedules.search(owner, all, anchor, 10).content())
                .extracting(Schedule::id)
                .containsExactly(mine.id(), after.id());
        assertThat(schedules.search(owner, all, anchor, 10).totalElements()).contains(2L);
        assertThat(schedules.findCountingDaysStartedBefore(owner, MONDAY.plusDays(7)))
                .isEmpty();

        unhide();

        assertThat(schedules.findOverlapping(owner, MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(mine.id(), hidden.id());
        assertThat(schedules.findCountingDaysStartedBefore(owner, MONDAY.plusDays(7)))
                .extracting(Schedule::id)
                .containsExactly(counting.id());
    }

    /** 멤버가 읽는 길(일정 id로)도 숨긴 모임 일정을 빼고 읽는다. */
    @Test
    void leavesHiddenTeamSchedulesOutOfTheMembersLists() {
        Schedule shown = teamSchedule(single("보이는 회의", MONDAY.plusHours(9)));
        Schedule hidden = teamSchedule(single("숨긴 회의", MONDAY.plusHours(10)));
        Schedule late = teamSchedule(single("밀린 제출", MONDAY.minusDays(3)));
        Schedule counting = teamSchedule(counting(MONDAY.minusDays(99)));
        assertThat(schedules.countOverdue(List.of(late.id()), MONDAY.minusDays(90), MONDAY))
                .isOne();
        hide(hidden.id(), late.id(), counting.id());
        List<UUID> ids = List.of(shown.id(), hidden.id(), late.id(), counting.id());
        OffsetDateTime anchor = MONDAY.minusDays(1);
        ScheduleSearchCriteria all = new ScheduleSearchCriteria(null, null, SchedulePeriod.ALL);

        assertThat(schedules.findOverlapping(ids, MONDAY, MONDAY.plusDays(1)))
                .extracting(Schedule::id)
                .containsExactly(shown.id());
        assertThat(schedules.findFromAnchor(ids, anchor, 10).content())
                .extracting(Schedule::id)
                .containsExactly(shown.id());
        assertThat(schedules.search(ids, Map.of(), all, anchor, 10).content())
                .extracting(Schedule::id)
                .containsExactly(shown.id());
        assertThat(schedules.findCountingDaysStartedBefore(ids, MONDAY.plusDays(7)))
                .isEmpty();
        assertThat(schedules.findOverdue(ids, MONDAY.minusDays(90), MONDAY, 10)).isEmpty();
        assertThat(schedules.countOverdue(ids, MONDAY.minusDays(90), MONDAY)).isZero();
    }

    /**
     * id로 고르는 읽기(달력 보기·AI 대상·공유 관리)와 AI 대상 찾기도 숨긴 모임 일정을 보지 않는다 — 삭제 대기 모임의
     * 일정은 어디에서도 보이지 않는다.
     */
    @Test
    void leavesHiddenTeamSchedulesOutOfByIdReadsAndAiTargets() {
        Schedule shown = teamSchedule(single("보이는 회의", MONDAY.plusHours(9)));
        Schedule hidden = teamSchedule(single("숨긴 회의", MONDAY.plusHours(10)));
        hide(hidden.id());
        List<UUID> ids = List.of(shown.id(), hidden.id());

        assertThat(schedules.findAllByIdInAndUserId(ids, owner))
                .extracting(Schedule::id)
                .containsExactly(shown.id());
        assertThat(schedules.findAllByIdIn(ids)).extracting(Schedule::id).containsExactly(shown.id());
        assertThat(schedules.findTargetCandidates(owner, new ScheduleTargetQuery(null, null, null, null, MONDAY, 10)))
                .extracting(ScheduleTargetView::id)
                .containsExactly(shown.id());
    }

    /** 일정 엔티티는 모임 칸을 쓰지 않는다 — 주인이 고쳐도 모임 칸과 숨김이 남는다. */
    @Test
    void keepsTheTeamColumnsWhenTheOwnerEditsTheSchedule() {
        Schedule meeting = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));
        jdbc.update("UPDATE teams SET moderated_hidden_at = now() WHERE id = ?", team);

        schedules.update(meeting.id(), owner, schedule -> schedule.applying(titled("모임 회의 4시")));

        ScheduleTeam kept = records.teamOf(meeting.id()).orElseThrow();
        assertThat(kept.teamId()).isEqualTo(team);
        assertThat(kept.ownerId()).isEqualTo(owner);
        assertThat(kept.audience()).isEqualTo(TeamAudience.SELECTED);
        assertThat(kept.applyOpen()).isTrue();
        assertThat(kept.isHidden()).isTrue();
        assertThat(schedules
                        .findByIdAndUserId(meeting.id(), owner)
                        .orElseThrow()
                        .title())
                .isEqualTo("모임 회의 4시");
    }

    @Test
    void readsTheTeamOnlyForTeamSchedules() {
        Schedule mine = save(single("내 일정", MONDAY.plusHours(9)));
        Schedule meeting = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));

        assertThat(records.teamOf(mine.id())).isEmpty();
        assertThat(records.teamsOf(List.of(mine.id(), meeting.id()))).containsOnlyKeys(meeting.id());
        assertThat(records.teamsOf(List.of())).isEmpty();
    }

    /** 응답 줄은 같은 id로 다시 적으면 상태가 바뀌고, 회차별 빠짐은 두 번 적어도 하나다. */
    @Test
    void savesRequestsAndSkips() {
        Schedule meeting = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));
        TeamScheduleRequest invite =
                TeamScheduleRequest.pending(meeting.id(), member, TeamRequestKind.INVITE, null, NOW);
        LocalDate date = LocalDate.parse("2026-10-12");
        TeamScheduleRequest reconfirm =
                TeamScheduleRequest.pending(meeting.id(), member, TeamRequestKind.RECONFIRM, date, NOW.plusSeconds(1));

        records.save(invite);
        records.save(reconfirm);
        records.save(invite.decided(TeamRequestStatus.DECLINED, member, NOW.plusSeconds(60)));
        records.skip(meeting.id(), member, date);
        records.skip(meeting.id(), member, date);

        assertThat(records.requestsOf(meeting.id(), member))
                .containsExactly(invite.decided(TeamRequestStatus.DECLINED, member, NOW.plusSeconds(60)), reconfirm);
        assertThat(records.requestsOf(meeting.id(), owner)).isEmpty();
        assertThat(records.skipsOf(meeting.id(), member)).containsExactly(date);
    }

    /**
     * 정리 작업({@code deleteTeam})은 모임 일정을 지움 표시로 남긴다 — 모임은 지움 표시로 남고(재설계 PR-D) 모임 곁 줄이 그 모임을 계속 가리킨다.
     * 일정에 걸린 참여 요청·빠짐은 남는다. 새로 지운 수를 돌려주고 두 번째는 0이다.
     */
    @Test
    void purgingTheTeamKeepsItsSchedulesAsDeletedRowsPointingAtTheTeam() {
        Schedule meeting = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));
        records.save(TeamScheduleRequest.pending(meeting.id(), member, TeamRequestKind.INVITE, null, NOW));
        records.skip(meeting.id(), member, LocalDate.parse("2026-10-12"));

        assertThat(records.deleteTeam(team)).isEqualTo(1);
        assertThat(records.deleteTeam(team)).as("이미 표시했다").isZero();

        assertThat(schedules.findByIdAndUserId(meeting.id(), owner)).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT s.deleted_via || ':' || (t.team_id = ?) FROM schedules s"
                                + " JOIN team_schedules t ON t.schedule_id = s.id WHERE s.id = ?",
                        String.class,
                        team,
                        meeting.id()))
                .isEqualTo("TEAM_DELETED:true");
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM team_schedule_requests WHERE schedule_id = ?", Long.class, meeting.id()))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_member_skips WHERE schedule_id = ?", Long.class, meeting.id()))
                .isEqualTo(1L);
    }

    /** 모임 행은 모임 일정이 가리키는 동안 지워지지 않는다(RESTRICT) — 전에는 지우면 트리거가 일정을 지움 표시했다. */
    @Test
    void theTeamRowCannotBeDeletedUnderItsSchedules() {
        teamSchedule(single("모임 회의", MONDAY.plusHours(10)));

        assertRejected(() -> jdbc.update("DELETE FROM teams WHERE id = ?", team));
    }

    // ---- 일정의 모임 칸 CHECK ----

    /** 모임 곁 줄의 모양 — 모임은 꼭 있고 성격·누구에게는 정한 값만(재설계 PR-D, 옛 일정 칸 CHECK를 옮겼다). */
    @Test
    void acceptsTheTeamRowsOnlyInTheirValidShapes() {
        UUID id = save(single("일정", MONDAY)).id();

        assertRejected(() -> jdbc.update(
                "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?, NULL, 'PLAIN', TRUE)",
                id));
        assertRejected(() -> jdbc.update(
                "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?, ?, 'MEETING', TRUE)",
                id,
                team));
        assertRejected(() -> jdbc.update(
                "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit) VALUES (?, ?, 'PLAIN', NULL)",
                id,
                team));
        assertRejected(() -> jdbc.update(
                "INSERT INTO team_schedules (schedule_id, team_id, kind, participants_can_edit)"
                        + " VALUES (?, ?, 'PLAIN', TRUE)",
                id,
                UUID.randomUUID()));
        assertRejected(
                () -> jdbc.update("INSERT INTO team_schedule_invites (schedule_id, scope) VALUES (?, 'ALL')", id));
        assertThatCode(() -> setTeam(id, team, "SELECTED", false, null)).doesNotThrowAnyException();
        assertRejected(() -> jdbc.update("UPDATE team_schedule_invites SET scope = 'SOME' WHERE schedule_id = ?", id));
        assertThatCode(() -> setTeam(id, team, "ALL", true, null)).doesNotThrowAnyException();
        assertThatCode(() -> setTeam(id, null, null, null, null)).doesNotThrowAnyException();
    }

    /** 모임 일정의 색·종류는 표를 건너는 규칙이라 CHECK가 없다 — 점검 ③(team_schedule_has_no_category_or_color)이 잡는다. */
    @Test
    void aColorOrCategoryOnATeamScheduleIsCaughtByCheckThree() {
        UUID category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '일정', '#6366F2', 0, 'PLAIN')",
                category,
                owner);
        UUID colored = teamSchedule(single("모임 회의", MONDAY)).id();
        UUID categorized = teamSchedule(single("모임 회식", MONDAY)).id();
        String check = com.jaeychoi.omnime.infrastructure.persistence.ProdShapeChecks.all().stream()
                .filter(found -> found.name().equals("team_schedule_has_no_category_or_color"))
                .findFirst()
                .orElseThrow()
                .sql();
        jdbc.update("UPDATE schedules SET color = '#FF8A00' WHERE id = ?", colored);
        jdbc.update("UPDATE schedules SET category_id = ? WHERE id = ?", category, categorized);

        assertThat(jdbc.queryForList(check, UUID.class)).contains(colored, categorized);
    }

    // ---- 응답 줄 CHECK와 고유 색인 ----

    @Test
    void namesAnOccurrenceOnlyOnAReconfirmationAndDecidesExactlyWhenNotPending() {
        UUID id = teamSchedule(single("모임 회의", MONDAY)).id();

        assertRejected(() -> insertRequest(id, "INVITE", LocalDate.parse("2026-10-12"), "PENDING", null));
        assertRejected(() -> insertRequest(id, "APPLY", LocalDate.parse("2026-10-12"), "PENDING", null));
        assertRejected(() -> insertRequest(id, "INVITE", null, "PENDING", NOW));
        assertRejected(() -> insertRequest(id, "INVITE", null, "DECLINED", null));
        assertRejected(() -> insertRequest(id, "MAYBE", null, "PENDING", null));
        assertRejected(() -> insertRequest(id, "INVITE", null, "LATER", null));
        assertThatCode(() -> insertRequest(id, "RECONFIRM", LocalDate.parse("2026-10-12"), "PENDING", null))
                .doesNotThrowAnyException();
        assertThatCode(() -> insertRequest(id, "INVITE", null, "EXPIRED", NOW)).doesNotThrowAnyException();
    }

    /** 요청·신청은 사람마다 갈래당 한 줄 — 상태와 상관없이. 요청과 신청은 서로 다른 줄이다. */
    @Test
    void keepsOneInviteAndOneApplicationPerPerson() {
        UUID id = teamSchedule(single("모임 회의", MONDAY)).id();
        insertRequest(id, "INVITE", null, "CANCELED", NOW);

        assertRejected(() -> insertRequest(id, "INVITE", null, "PENDING", null));
        assertThatCode(() -> insertRequest(id, "APPLY", null, "PENDING", null)).doesNotThrowAnyException();
        assertRejected(() -> insertRequest(id, "APPLY", null, "DECLINED", NOW));
    }

    /** 기다리는 다시 묻기는 (사람, 회차)마다 하나 — 계열 전체(회차 없음)도 하나로 센다. 닫힌 줄은 얼마든지 남는다. */
    @Test
    void keepsOnePendingReconfirmationPerOccurrenceIncludingTheWholeSeries() {
        UUID id = teamSchedule(single("모임 회의", MONDAY)).id();
        LocalDate date = LocalDate.parse("2026-10-12");
        insertRequest(id, "RECONFIRM", null, "PENDING", null);
        insertRequest(id, "RECONFIRM", date, "PENDING", null);

        assertRejected(() -> insertRequest(id, "RECONFIRM", null, "PENDING", null));
        assertRejected(() -> insertRequest(id, "RECONFIRM", date, "PENDING", null));
        assertThatCode(() -> insertRequest(id, "RECONFIRM", date.plusWeeks(1), "PENDING", null))
                .doesNotThrowAnyException();
        assertThatCode(() -> insertRequest(id, "RECONFIRM", null, "ACCEPTED", NOW))
                .doesNotThrowAnyException();
        assertThatCode(() -> insertRequest(id, "RECONFIRM", null, "EXPIRED", NOW))
                .doesNotThrowAnyException();
    }

    /** 빠진 회차를 일정 여럿·사람 여럿으로 한 번에 읽는다. */
    @Test
    void readsSkipsForAViewerAndPerOccurrence() {
        Schedule first = teamSchedule(single("첫 모임", MONDAY.plusHours(10)));
        Schedule second = teamSchedule(single("둘째 모임", MONDAY.plusHours(12)));
        LocalDate date = LocalDate.parse("2026-10-12");
        records.skip(first.id(), member, date);
        records.skip(first.id(), owner, date);
        records.skip(second.id(), member, date.plusDays(7));

        assertThat(records.skipsOf(List.of(first.id(), second.id()), member))
                .isEqualTo(Map.of(first.id(), Set.of(date), second.id(), Set.of(date.plusDays(7))));
        assertThat(records.skipsFor(List.of(first.id())))
                .isEqualTo(Map.of(first.id(), Map.of(date, Set.of(member, owner))));
        assertThat(records.skipsOf(List.of(), member)).isEmpty();
    }

    /**
     * 계열을 나누면 뒷부분에 모임 칸(주인이 넘어간 때까지)이 옮겨 적히고, 요청·신청은 같은 상태로 복사되고, 뒷부분 회차의 기다리는 다시 묻기와 빠짐은 옮겨 간다.
     * 계열 전체의 다시 묻기와 앞선 회차의 것은 남는다.
     */
    @Test
    void splitsTheTeamRecordsOffToTheTail() {
        Schedule series = teamSchedule(single("주간 회의", MONDAY.plusHours(10)));
        Schedule tail = save(single("주간 회의", MONDAY.plusDays(7).plusHours(10)));
        LocalDate before = LocalDate.parse("2026-10-05");
        LocalDate after = LocalDate.parse("2026-10-19");
        TeamScheduleRequest invite = TeamScheduleRequest.pending(series.id(), member, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.ACCEPTED, member, NOW.plusSeconds(1));
        TeamScheduleRequest seriesQuestion =
                TeamScheduleRequest.pending(series.id(), member, TeamRequestKind.RECONFIRM, null, NOW);
        TeamScheduleRequest early =
                TeamScheduleRequest.pending(series.id(), member, TeamRequestKind.RECONFIRM, before, NOW);
        TeamScheduleRequest late =
                TeamScheduleRequest.pending(series.id(), member, TeamRequestKind.RECONFIRM, after, NOW);
        List.of(invite, seriesQuestion, early, late).forEach(records::save);
        records.skip(series.id(), member, before);
        records.skip(series.id(), member, after);
        records.dismiss(series.id(), owner, NOW);
        TeamScheduleRows.handedOver(jdbc, series.id(), NOW);
        jdbc.update("UPDATE team_schedules SET participants_can_edit = FALSE WHERE schedule_id = ?", series.id());

        records.splitOff(series.id(), tail.id(), LocalDate.parse("2026-10-12"));

        assertThat(records.teamOf(tail.id())).hasValueSatisfying(team -> {
            assertThat(team.teamId()).isEqualTo(this.team);
            assertThat(team.audience()).isEqualTo(TeamAudience.SELECTED);
            assertThat(team.applyOpen()).isTrue();
            assertThat(team.handedOverAt()).isEqualTo(NOW);
            assertThat(team.participantsCanEdit()).isFalse();
        });
        assertThat(records.requestsOf(tail.id(), member))
                .extracting(TeamScheduleRequest::kind, TeamScheduleRequest::occurrenceDate, TeamScheduleRequest::status)
                .containsExactlyInAnyOrder(
                        tuple(TeamRequestKind.INVITE, null, TeamRequestStatus.ACCEPTED),
                        tuple(TeamRequestKind.RECONFIRM, null, TeamRequestStatus.PENDING),
                        tuple(TeamRequestKind.RECONFIRM, after, TeamRequestStatus.PENDING));
        assertThat(records.requestsOf(series.id(), member))
                .extracting(TeamScheduleRequest::id)
                .containsExactlyInAnyOrder(invite.id(), seriesQuestion.id(), early.id());
        assertThat(records.skipsOf(tail.id(), member)).containsExactly(after);
        assertThat(records.skipsOf(series.id(), member)).containsExactly(before);
        assertThat(records.dismissedOf(List.of(series.id(), tail.id()), owner))
                .containsExactlyInAnyOrder(series.id(), tail.id());
    }

    /**
     * 관심 없음은 (일정, 사람)마다 한 줄이고 다시 두어도 처음 둔 때 그대로다. 풀기는 없어도 된다. 모임을 떠나면 그 모임 일정의 것만 지우고,
     * 일정이 지워지면 함께 지워진다.
     */
    @Test
    void keepsOneDismissalPerPersonAndClearsItPerScheduleTeamAndDeletion() {
        Schedule meeting = teamSchedule(single("모임 회의", MONDAY.plusHours(10)));
        Schedule party = teamSchedule(single("회식", MONDAY.plusDays(1)));
        Schedule mine = save(single("내 일정", MONDAY.plusHours(9)));
        UUID otherTeam = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                otherTeam,
                new byte[] {1});
        try {
            Schedule elsewhere = save(single("다른 모임 회의", MONDAY.plusHours(11)));
            setTeam(elsewhere.id(), otherTeam, "SELECTED", true, null);

            records.dismiss(meeting.id(), member, NOW);
            records.dismiss(meeting.id(), member, NOW.plusSeconds(60));
            records.dismiss(party.id(), member, NOW);
            records.dismiss(elsewhere.id(), member, NOW);
            records.dismiss(meeting.id(), owner, NOW);

            assertThat(jdbc.queryForObject(
                                    "SELECT dismissed_at FROM team_schedule_dismissals WHERE schedule_id = ? AND user_id = ?",
                                    OffsetDateTime.class,
                                    meeting.id(),
                                    member)
                            .toInstant())
                    .isEqualTo(NOW);
            assertThat(records.dismissedOf(List.of(meeting.id(), party.id(), mine.id()), member))
                    .containsExactlyInAnyOrder(meeting.id(), party.id());
            assertThat(records.dismissedOf(List.of(), member)).isEmpty();

            records.undismiss(party.id(), member);
            records.undismiss(party.id(), member);
            assertThat(records.dismissedOf(List.of(party.id()), member)).isEmpty();

            records.clearDismissals(team, member);
            assertThat(records.dismissedOf(List.of(meeting.id(), elsewhere.id()), member))
                    .containsExactly(elsewhere.id());
            assertThat(records.dismissedOf(List.of(meeting.id()), owner)).containsExactly(meeting.id());

            // 지우기는 지움 표시라 관심 없음 줄이 남는다 — 되살리면 그대로 돌아온다.
            schedules.deleteById(meeting.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
            assertThat(jdbc.queryForObject(
                            "SELECT COUNT(*) FROM team_schedule_dismissals WHERE schedule_id = ?",
                            Long.class,
                            meeting.id()))
                    .isEqualTo(1L);
        } finally {
            TeamCleanup.delete(jdbc, "id = ?", otherTeam);
        }
    }

    /** 정기 작업의 후보는 일정이 시작한 기다리는 줄만, id 차례로 쪽을 나눠. 닫기는 아직 기다리는 줄에만 먹는다. */
    @Test
    void pagesPendingRequestsOfStartedSchedulesAndExpiresOnlyPendingOnes() {
        Schedule started = teamSchedule(single("지난 회의", MONDAY.minusDays(2)));
        Schedule ahead = teamSchedule(single("다음 회의", MONDAY.plusDays(2)));
        UUID other = user("다른 사람");
        TeamScheduleRequest first =
                TeamScheduleRequest.pending(started.id(), member, TeamRequestKind.INVITE, null, NOW);
        TeamScheduleRequest second =
                TeamScheduleRequest.pending(started.id(), other, TeamRequestKind.INVITE, null, NOW);
        TeamScheduleRequest notYet = TeamScheduleRequest.pending(ahead.id(), member, TeamRequestKind.INVITE, null, NOW);
        TeamScheduleRequest apply = TeamScheduleRequest.pending(started.id(), owner, TeamRequestKind.APPLY, null, NOW);
        List.of(first, second, notYet, apply).forEach(records::save);
        Instant now = MONDAY.toInstant();
        try {
            List<TeamScheduleRequest> page = records.pendingStartedBy(TeamRequestKind.INVITE, now, null, 1);
            List<TeamScheduleRequest> next = records.pendingStartedBy(
                    TeamRequestKind.INVITE, now, page.getFirst().id(), 1);

            assertThat(page).hasSize(1);
            assertThat(List.of(page.getFirst().id(), next.getFirst().id()))
                    .containsExactlyInAnyOrder(first.id(), second.id());
            assertThat(records.pendingStartedBy(
                            TeamRequestKind.INVITE, now, next.getFirst().id(), 1))
                    .isEmpty();
            assertThat(records.expire(first.id(), now)).isTrue();
            assertThat(records.expire(first.id(), now)).as("already closed").isFalse();
            assertThat(records.requestsOf(started.id(), member)).singleElement().satisfies(request -> {
                assertThat(request.status()).isEqualTo(TeamRequestStatus.EXPIRED);
                assertThat(request.decidedBy()).isNull();
            });
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", other);
        }
    }

    private Schedule save(NewSchedule input) {
        return schedules.save(Schedule.create(owner, input));
    }

    private Schedule teamSchedule(NewSchedule input) {
        Schedule saved = save(input);
        setTeam(saved.id(), team, "SELECTED", true, null);
        return saved;
    }

    /** 숨김은 모임 상태다 — 운영자가 숨긴 모임으로 옮긴다(재설계 PR-D). */
    private UUID hiddenTeam;

    private void hide(UUID... scheduleIds) {
        if (hiddenTeam == null) {
            hiddenTeam = TeamScheduleRows.hiddenTeam(jdbc);
        }
        TeamScheduleRows.moveTo(jdbc, hiddenTeam, scheduleIds);
    }

    private void unhide() {
        TeamScheduleRows.unhide(jdbc, hiddenTeam);
    }

    private void setTeam(UUID scheduleId, UUID teamId, String audience, Boolean applyOpen, Instant hiddenAt) {
        if (teamId == null) {
            TeamScheduleRows.detach(jdbc, scheduleId);
            return;
        }
        TeamScheduleRows.attach(jdbc, scheduleId, teamId, audience, Boolean.TRUE.equals(applyOpen));
        if (hiddenAt != null) {
            hide(scheduleId);
        }
    }

    private void insertRequest(
            UUID scheduleId, String kind, LocalDate occurrenceDate, String status, Instant decidedAt) {
        jdbc.update(
                "INSERT INTO team_schedule_requests (id, schedule_id, user_id, kind, occurrence_date, status, created_at,"
                        + " decided_at) VALUES (?, ?, ?, ?, ?, ?, now(), ?)",
                UUID.randomUUID(),
                scheduleId,
                member,
                kind,
                occurrenceDate,
                status,
                decidedAt == null ? null : java.sql.Timestamp.from(decidedAt));
    }

    private static void assertRejected(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(DataIntegrityViolationException.class);
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(
                title, null, null, null, null, null, null, null, null, false, null, null, null, null, null, null, false,
                null, false);
    }

    private static NewSchedule single(String title, OffsetDateTime startAt) {
        return new NewSchedule(title, null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private static NewSchedule counting(OffsetDateTime startAt) {
        return new NewSchedule(
                "사귄 날",
                null,
                startAt,
                null,
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence.NONE,
                null,
                null,
                List.of(),
                null,
                List.of(100));
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
