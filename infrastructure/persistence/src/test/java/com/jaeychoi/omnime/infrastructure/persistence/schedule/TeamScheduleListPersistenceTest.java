package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePage;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePerson;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 모임 일정 묶음 ②의 두 번째 PR이 더한 조회를 실제 Postgres에서 본다 — 모임 일정 칸 고르기(보이는 것만·예정/지난·커서), 내가 답할
 * 것, 모임 칸 적기와 성격, 성격이 곧 일정의 성격인지, 할 일 성격의 내 모임 일정, 그리고 공유 관리·공유 한도가 모임 일정을 세지 않는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TeamScheduleListPersistenceTest {

    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-10-05T10:00:00+09:00");
    private static final OffsetDateTime ANCHOR = OffsetDateTime.parse("2026-10-04T00:00:00+09:00");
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

    @Autowired
    private DataCipher cipher;

    private JpaScheduleRepository schedules;
    private JdbcTeamScheduleRecords records;
    private JdbcTeamScheduleQueries queries;
    private JdbcScheduleMembers members;
    private JdbcMySharing sharing;
    private JdbcShareLinks links;
    private UUID creator;
    private UUID amy;
    private UUID ben;
    private UUID gone;
    private UUID team;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        schedules = new JpaScheduleRepository(scheduleJpaRepository, reminderJpaRepository, transactions);
        records = new JdbcTeamScheduleRecords(named, transactions);
        queries = new JdbcTeamScheduleQueries(named);
        members = new JdbcScheduleMembers(named, transactions);
        sharing = new JdbcMySharing(named, transactions);
        links = new JdbcShareLinks(named, transactions, cipher);
        creator = user("민지");
        amy = user("현우");
        ben = user("서연");
        gone = user("탈퇴");
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM teams WHERE id = ?", team);
        jdbc.update("DELETE FROM schedules WHERE user_id IN (?, ?, ?, ?)", creator, amy, ben, gone);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?, ?)", creator, amy, ben, gone);
    }

    /** 모임 연동의 재공지 판정 — 같은 방에서 온 모임 일정이 창 안에 시작하면 있다고 답한다. 방 id로만 맞댄다. */
    @Test
    void findsATeamScheduleFromTheSameRoomWithinTheWindow() {
        Schedule fromRoom = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        jdbc.update(
                "UPDATE schedules SET source_platform = 'slack', source_room_id = 'C123' WHERE id = ?", fromRoom.id());
        OffsetDateTime startAt = fromRoom.startAt();

        assertThat(queries.hasFromRoom(team, "Slack", "c123", startAt.minusMinutes(10), startAt.plusMinutes(10)))
                .isTrue();
        assertThat(queries.hasFromRoom(team, "slack", "C999", startAt.minusMinutes(10), startAt.plusMinutes(10)))
                .isFalse();
        assertThat(queries.hasFromRoom(team, "slack", "C123", startAt.plusHours(1), startAt.plusHours(2)))
                .isFalse();
        assertThat(queries.hasFromRoom(
                        UUID.randomUUID(), "slack", "C123", startAt.minusMinutes(10), startAt.plusMinutes(10)))
                .isFalse();
    }

    @Test
    void picksOnlyTheTeamSchedulesEachPersonCanSee() {
        Schedule open = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule closed = teamSchedule(at(1), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule invited = teamSchedule(at(2), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule joined = teamSchedule(at(3), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule anniversary = teamSchedule(at(4), TeamAudience.ALL, true, TeamCategoryType.ANNIVERSARY);
        Schedule declinedApply = teamSchedule(at(5), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(6), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(invited.id(), amy, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(declinedApply.id(), amy, TeamRequestKind.APPLY, null, NOW)
                .decided(TeamRequestStatus.DECLINED, creator, NOW));
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                joined.id(),
                amy);
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());

        assertThat(queries.visibleIn(team, amy, false, TeamScheduleScope.UPCOMING, ANCHOR, null, 20))
                .containsExactly(open.id(), invited.id(), joined.id(), anniversary.id(), declinedApply.id());
        assertThat(queries.visibleIn(team, ben, false, TeamScheduleScope.UPCOMING, ANCHOR, null, 20))
                .containsExactly(open.id(), anniversary.id());
        assertThat(queries.visibleIn(team, ben, true, TeamScheduleScope.UPCOMING, ANCHOR, null, 20))
                .containsExactly(
                        open.id(), closed.id(), invited.id(), joined.id(), anniversary.id(), declinedApply.id());
        assertThat(queries.visibleIn(team, creator, false, TeamScheduleScope.UPCOMING, ANCHOR, null, 20))
                .hasSize(6);
    }

    @Test
    void readsTheTeamSchedulesInMyCalendarAcrossTeamsInOneQuery() {
        Schedule owned = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule joined = teamSchedule(at(1), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule invited = teamSchedule(at(2), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(3), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(invited.id(), amy, TeamRequestKind.INVITE, null, NOW));
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                joined.id(),
                amy);
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                hidden.id(),
                amy);
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());
        UUID otherTeam = UUID.randomUUID();

        assertThat(records.inCalendarOf(amy, Set.of(team, otherTeam)))
                .extracting(ScheduleTeam::scheduleId)
                .containsExactlyInAnyOrder(joined.id());
        assertThat(records.inCalendarOf(creator, Set.of(team)))
                .extracting(ScheduleTeam::scheduleId)
                .containsExactlyInAnyOrder(owned.id(), joined.id(), invited.id());
        assertThat(records.inCalendarOf(ben, Set.of(team))).isEmpty();
        assertThat(records.inCalendarOf(creator, Set.of(otherTeam))).isEmpty();
        assertThat(records.inCalendarOf(creator, Set.of())).isEmpty();
    }

    @Test
    void splitsUpcomingFromPastAndContinuesAfterTheCursor() {
        Schedule past = teamSchedule(at(-3), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule older = teamSchedule(at(-5), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule first = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule second = teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule weekly = teamSchedule(
                new NewSchedule(
                        "주간 회의",
                        null,
                        MONDAY.minusDays(30),
                        MONDAY.minusDays(30).plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null),
                TeamAudience.ALL,
                true,
                TeamCategoryType.PLAIN);

        assertThat(queries.visibleIn(team, amy, false, TeamScheduleScope.UPCOMING, ANCHOR, null, 20))
                .containsExactly(weekly.id(), first.id(), second.id());
        assertThat(queries.visibleIn(
                        team,
                        amy,
                        false,
                        TeamScheduleScope.UPCOMING,
                        ANCHOR,
                        new ScheduleCursor(ANCHOR, first.startAt(), first.id()),
                        20))
                .containsExactly(second.id());
        assertThat(queries.visibleIn(team, amy, false, TeamScheduleScope.PAST, ANCHOR, null, 20))
                .containsExactly(past.id(), older.id());
        assertThat(queries.visibleIn(
                        team,
                        amy,
                        false,
                        TeamScheduleScope.PAST,
                        ANCHOR,
                        new ScheduleCursor(ANCHOR, past.startAt(), past.id()),
                        20))
                .containsExactly(older.id());
    }

    /**
     * 멤버가 아닌 사람에게 알리는 앞으로 일정 수 — 멤버 모두에게 보낸 것만, 예정 갈래와 같은 뜻(앞으로 회차가 남은 반복 포함)으로,
     * 숨긴 것·취소한 것은 빼고, 여러 모임을 한 번에 센다. 하나도 없는 모임은 결과에 없다.
     */
    @Test
    void countsOpenUpcomingSchedulesOfSeveralTeamsAtOnce() {
        teamSchedule(at(-3), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.ANNIVERSARY);
        teamSchedule(
                new NewSchedule(
                        "주간 회의",
                        null,
                        MONDAY.minusDays(30),
                        MONDAY.minusDays(30).plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.WEEKLY,
                        null),
                TeamAudience.ALL,
                true,
                TeamCategoryType.PLAIN);
        teamSchedule(at(2), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        teamSchedule(at(3), TeamAudience.SELECTED, false, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(4), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());
        Schedule cancelled = teamSchedule(at(5), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        jdbc.update("UPDATE schedules SET status = 'CANCELLED' WHERE id = ?", cancelled.id());
        UUID other = UUID.randomUUID();
        UUID quiet = UUID.randomUUID();
        for (UUID id : List.of(other, quiet)) {
            jdbc.update(
                    "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                    id,
                    new byte[] {1});
        }
        try {
            Schedule elsewhere = schedules.save(Schedule.create(creator, at(0)));
            records.attach(new ScheduleTeam(
                    elsewhere.id(), creator, other, TeamAudience.ALL, true, null, TeamCategoryType.PLAIN, null, true));

            assertThat(queries.openUpcomingCountsIn(List.of(team, other, quiet), ANCHOR))
                    .containsOnly(Map.entry(team, 3), Map.entry(other, 1));
            assertThat(queries.openUpcomingCountsIn(List.of(), ANCHOR)).isEmpty();
        } finally {
            jdbc.update("DELETE FROM teams WHERE id IN (?, ?)", other, quiet);
        }
    }

    @Test
    void collectsPendingInvitesAndReconfirmationsButNotApplicationsOrHiddenOnes() {
        Schedule invited = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule asked = teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule applied = teamSchedule(at(2), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(3), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(invited.id(), amy, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(asked.id(), amy, TeamRequestKind.RECONFIRM, null, NOW));
        records.save(TeamScheduleRequest.pending(applied.id(), amy, TeamRequestKind.APPLY, null, NOW));
        records.save(TeamScheduleRequest.pending(hidden.id(), amy, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(asked.id(), ben, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.DECLINED, ben, NOW));
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());

        assertThat(queries.pendingAnswersOf(amy))
                .extracting(TeamScheduleRequest::scheduleId)
                .containsExactlyInAnyOrder(invited.id(), asked.id());
        assertThat(queries.pendingAnswersOf(ben)).isEmpty();
    }

    /**
     * AI 대화의 참여 답이 고를 요청 — 아직 시작 전인 참여 요청 중 기다리는 것과 불참한 것("역시 갈게"), 시작이 이른 차례. 시작한 일정·답한
     * 것·다시 묻기·숨긴 일정은 빠진다.
     */
    @Test
    void answerableInvitesAreTheUpcomingPendingOrDeclinedOnes() {
        OffsetDateTime now = MONDAY.plusDays(1);
        Schedule started = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule later = teamSchedule(at(5), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule declined = teamSchedule(at(3), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule joined = teamSchedule(at(2), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule asked = teamSchedule(at(4), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(6), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(started.id(), amy, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(later.id(), amy, TeamRequestKind.INVITE, null, NOW));
        records.save(TeamScheduleRequest.pending(declined.id(), amy, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.DECLINED, amy, NOW));
        records.save(TeamScheduleRequest.pending(joined.id(), amy, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.ACCEPTED, amy, NOW));
        records.save(TeamScheduleRequest.pending(asked.id(), amy, TeamRequestKind.RECONFIRM, null, NOW));
        records.save(TeamScheduleRequest.pending(hidden.id(), amy, TeamRequestKind.INVITE, null, NOW));
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());

        assertThat(queries.answerableInvitesOf(amy, now))
                .extracting(TeamScheduleRequest::scheduleId)
                .containsExactly(declined.id(), later.id());
    }

    @Test
    void attachesTheTeamFieldsWithTheTypeAndReadsThemBack() {
        Schedule saved = schedules.save(Schedule.create(creator, at(0)));

        records.attach(new ScheduleTeam(
                saved.id(),
                creator,
                team,
                TeamAudience.SELECTED,
                false,
                null,
                TeamCategoryType.ITINERARY,
                null,
                false));

        ScheduleTeam read = records.teamOf(saved.id()).orElseThrow();
        assertThat(read.participantsCanEdit()).isFalse();
        assertThat(read.categoryType()).isEqualTo(TeamCategoryType.ITINERARY);
        assertThat(read.handedOver()).isFalse();
        assertThat(read.audience()).isEqualTo(TeamAudience.SELECTED);
        assertThat(records.ofTeam(team, TeamCategoryType.ITINERARY))
                .extracting(ScheduleTeam::scheduleId)
                .containsExactly(saved.id());
        assertThat(records.ofTeam(team, TeamCategoryType.PLAIN)).isEmpty();
    }

    @Test
    void theTeamTypeIsTheScheduleTypeAndTodosAreFoundByType() {
        Schedule todo = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.TODO);
        Schedule plain = teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule personal = schedules.save(Schedule.create(creator, at(2)));

        assertThat(members.ownerCategoryTypesOf(List.of(todo.id(), plain.id(), personal.id())))
                .containsEntry(todo.id(), "TODO")
                .containsEntry(plain.id(), "PLAIN")
                .doesNotContainKey(personal.id());
        assertThat(records.ownedOfTypes(creator, Set.of(TeamCategoryType.TODO))).containsExactly(todo.id());
        assertThat(records.ownedOfTypes(amy, Set.of(TeamCategoryType.TODO))).isEmpty();
    }

    @Test
    void countsWaitingApplicationsAndReadsRequestsInBatches() {
        Schedule review = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(review.id(), amy, TeamRequestKind.APPLY, null, NOW));
        records.save(TeamScheduleRequest.pending(review.id(), ben, TeamRequestKind.APPLY, null, NOW)
                .decided(TeamRequestStatus.CANCELED, ben, NOW));

        assertThat(records.pendingApplicationCountsOf(List.of(review.id()))).containsEntry(review.id(), 1);
        assertThat(records.requestsOf(List.of(review.id()), amy).get(review.id()))
                .hasSize(1);
        assertThat(records.requestsFor(review.id())).hasSize(2);
    }

    @Test
    void reopensAnApplicationOnTheSameRow() {
        Schedule review = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        TeamScheduleRequest canceled = TeamScheduleRequest.pending(review.id(), amy, TeamRequestKind.APPLY, null, NOW)
                .decided(TeamRequestStatus.CANCELED, amy, NOW);
        records.save(canceled);

        records.save(canceled.reopened(NOW.plusSeconds(60)));

        assertThat(records.requestsOf(review.id(), amy)).singleElement().satisfies(row -> {
            assertThat(row.status()).isEqualTo(TeamRequestStatus.PENDING);
            assertThat(row.decidedAt()).isNull();
        });
    }

    @Test
    void deletesOneRequestRow() {
        Schedule review = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.ANNIVERSARY);
        TeamScheduleRequest marker = TeamScheduleRequest.pending(review.id(), amy, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.CANCELED, amy, NOW);
        records.save(marker);
        records.save(TeamScheduleRequest.pending(review.id(), ben, TeamRequestKind.INVITE, null, NOW));

        records.delete(marker);
        records.delete(marker);

        assertThat(records.requestsOf(review.id(), amy)).isEmpty();
        assertThat(records.requestsOf(review.id(), ben)).hasSize(1);
    }

    @Test
    void teamSchedulesAreNotSharingInTheManagementListNorTheSharedScheduleCount() {
        Schedule teamOne = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule shared = schedules.save(Schedule.create(creator, at(1)));
        for (UUID scheduleId : List.of(teamOne.id(), shared.id())) {
            jdbc.update(
                    "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', now())",
                    scheduleId,
                    amy);
        }

        assertThat(sharing.owned(creator, NOW, null, 20))
                .extracting(entry -> entry.scheduleId())
                .containsExactly(shared.id());
        assertThat(sharing.received(amy, null, 20))
                .extracting(entry -> entry.scheduleId())
                .containsExactly(shared.id());
        assertThat(sharing.summaryOf(creator, NOW).ownedSchedules()).isEqualTo(1);
        assertThat(sharing.summaryOf(amy, NOW).receivedSchedules()).isEqualTo(1);
        assertThat(links.locked(shared.id(), locked -> locked.sharedScheduleCountOfOwner(NOW)))
                .contains(1);
    }

    @Test
    void aTeamScheduleMustHaveATypeAndAPersonalOneMustNot() {
        Schedule saved = schedules.save(Schedule.create(creator, at(0)));

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE schedules SET team_id = ?, team_audience = 'ALL', team_apply_open = TRUE WHERE id = ?",
                        team,
                        saved.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE schedules SET team_category_type = 'TODO' WHERE id = ?", saved.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE schedules SET team_id = ?, team_audience = 'ALL', team_apply_open = TRUE,"
                                + " team_category_type = 'MEETING' WHERE id = ?",
                        team,
                        saved.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 참여자 편집은 모임 일정이면 정해져 있고 개인 일정에는 없다. 바꾸면 그대로 다시 읽힌다(성격·누구에게는 그대로). */
    @Test
    void aTeamScheduleMustSayWhetherParticipantsEditAndChangingItKeepsTheOtherTeamFields() {
        Schedule saved = schedules.save(Schedule.create(creator, at(0)));

        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE schedules SET team_id = ?, team_audience = 'ALL', team_apply_open = TRUE,"
                                + " team_category_type = 'PLAIN' WHERE id = ?",
                        team,
                        saved.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() ->
                        jdbc.update("UPDATE schedules SET team_participants_can_edit = TRUE WHERE id = ?", saved.id()))
                .isInstanceOf(DataIntegrityViolationException.class);

        Schedule todo = teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.TODO);
        records.attach(records.teamOf(todo.id()).orElseThrow().withParticipantsCanEdit(false));

        ScheduleTeam read = records.teamOf(todo.id()).orElseThrow();
        assertThat(read.participantsCanEdit()).isFalse();
        assertThat(read.categoryType()).isEqualTo(TeamCategoryType.TODO);
        assertThat(read.audience()).isEqualTo(TeamAudience.ALL);
    }

    @Test
    void readsTheEarliestMembersOfEverySchedulePerLimitInOneQuery() {
        Schedule crowded = teamSchedule(at(0), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule small = teamSchedule(at(1), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        Schedule empty = teamSchedule(at(2), TeamAudience.ALL, true, TeamCategoryType.PLAIN);
        join(crowded, ben, 2);
        join(crowded, amy, 1);
        join(crowded, gone, 3);
        join(small, gone, 1);

        assertThat(members.firstMemberIdsOf(List.of(crowded.id(), small.id(), empty.id()), 2))
                .containsOnlyKeys(crowded.id(), small.id())
                .containsEntry(crowded.id(), List.of(amy, ben))
                .containsEntry(small.id(), List.of(gone));
        assertThat(members.firstMemberIdsOf(List.of(), 2)).isEmpty();
    }

    @Test
    void listsRowsWithAPreviewAndCountsUpcomingDismissalsOnEveryPage() {
        ListTeamSchedules list = new ListTeamSchedules(
                queries,
                new JpaJoinedScheduleQueries(schedules),
                records,
                members,
                everyoneIsAMember(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        Schedule review = teamSchedule(at(0), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        join(review, ben, 3);
        join(review, gone, 2);
        join(review, amy, 1);
        jdbc.update("UPDATE users SET anonymized_at = now() WHERE id = ?", gone);
        Schedule first = teamSchedule(at(1), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        Schedule second = teamSchedule(at(2), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        Schedule invited = teamSchedule(at(3), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        Schedule past = teamSchedule(at(-3), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        Schedule hidden = teamSchedule(at(4), TeamAudience.SELECTED, true, TeamCategoryType.PLAIN);
        records.save(TeamScheduleRequest.pending(invited.id(), amy, TeamRequestKind.INVITE, null, NOW));
        jdbc.update("UPDATE schedules SET team_hidden_at = now() WHERE id = ?", hidden.id());
        // 신청 가능인 예정 둘만 센다 — 지난 것·숨긴 것·참여 요청을 받은 것은 관심 없음 줄이 있어도 세지 않는다.
        for (Schedule dismissed : List.of(first, second, invited, past, hidden)) {
            records.dismiss(dismissed.id(), amy, NOW);
        }

        TeamSchedulePage page = list.list(amy, team, TeamScheduleScope.UPCOMING, null, 1);
        TeamSchedulePage next = list.list(amy, team, TeamScheduleScope.UPCOMING, page.nextCursor(), 3);

        TeamScheduleRow row = page.content().getFirst();
        assertThat(row.schedule().id()).isEqualTo(review.id());
        assertThat(row.participantCount()).isEqualTo(4);
        assertThat(row.participantPreview())
                .containsExactly(
                        new TeamSchedulePerson(creator, "민지-" + creator),
                        new TeamSchedulePerson(amy, "현우-" + amy),
                        new TeamSchedulePerson(gone, null));
        assertThat(page.dismissedCount()).isEqualTo(2);
        assertThat(next.content())
                .extracting(found -> found.schedule().id())
                .containsExactly(first.id(), second.id(), invited.id());
        assertThat(next.content().getFirst().participantPreview())
                .containsExactly(new TeamSchedulePerson(creator, "민지-" + creator));
        assertThat(next.dismissedCount()).isEqualTo(2);
        assertThat(list.list(amy, team, TeamScheduleScope.PAST, null, 20).dismissedCount())
                .isEqualTo(2);
        assertThat(list.list(ben, team, TeamScheduleScope.UPCOMING, null, 20).dismissedCount())
                .isZero();
    }

    private void join(Schedule schedule, UUID userId, int secondsAfterNow) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, 'EDITOR', ?)",
                schedule.id(),
                userId,
                NOW.plusSeconds(secondsAfterNow).atOffset(ZoneOffset.UTC));
    }

    /** 모임 자리는 모임 모듈의 것이다 — 이 시험은 모두 진행 중인 모임의 멤버로 둔다. */
    private static TeamDirectory everyoneIsAMember() {
        return new TeamDirectory() {
            @Override
            public Optional<TeamMemberRole> roleOf(UUID teamId, UUID userId) {
                return Optional.of(TeamMemberRole.MEMBER);
            }

            @Override
            public Optional<TeamLifecycle> statusOf(UUID teamId) {
                return Optional.of(TeamLifecycle.ACTIVE);
            }

            @Override
            public Optional<Instant> endsAtOf(UUID teamId) {
                return Optional.empty();
            }

            @Override
            public List<TeamMembership> membersOf(UUID teamId) {
                return List.of();
            }

            @Override
            public Map<UUID, TeamCard> cardsOf(Collection<UUID> teamIds) {
                return Map.of();
            }
        };
    }

    private Schedule teamSchedule(NewSchedule input, TeamAudience audience, boolean applyOpen, TeamCategoryType type) {
        Schedule saved = schedules.save(Schedule.create(creator, input));
        records.attach(new ScheduleTeam(saved.id(), creator, team, audience, applyOpen, null, type, null, true));
        return saved;
    }

    private static NewSchedule at(int days) {
        OffsetDateTime startAt = MONDAY.plusDays(days);
        return new NewSchedule("회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of());
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
