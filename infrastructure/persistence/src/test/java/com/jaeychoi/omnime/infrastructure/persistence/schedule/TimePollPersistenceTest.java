package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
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

import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 시간 투표를 실제 Postgres에 건다 — 왕복(잠근 글·날짜·시각·미리 알림), 답을 통째로 갈아 끼우기, 마감, 목록 질의, 그리고 CHECK와 부분
 * 고유 색인이 틀린 줄을 거절하는지. 사람이 지워지면 그 사람의 칸이 따라 지워지는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class TimePollPersistenceTest {

    private static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate OCT_15 = LocalDate.of(2026, 10, 15);
    private static final LocalDate OCT_16 = LocalDate.of(2026, 10, 16);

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

    private JdbcTimePolls polls;
    private UUID creator;
    private UUID member;
    private UUID team;

    @BeforeEach
    void setUp() {
        polls = new JdbcTimePolls(
                new NamedParameterJdbcTemplate(jdbc), new TransactionTemplate(transactionManager), cipher);
        creator = user("민지");
        member = user("현우");
        team = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO teams (id, name_enc, color, created_at, updated_at) VALUES (?, ?, '#6366F2', now(), now())",
                team,
                new byte[] {1});
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM teams WHERE id = ?", team);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", creator, member);
    }

    @Test
    void roundTripsAPollWithSealedTextDatesAndReminders() {
        TimePoll poll = stored(TimePollDateMode.DATES);

        TimePoll found = polls.find(poll.id()).orElseThrow();

        assertThat(found).isEqualTo(poll);
        assertThat(found.dates()).containsExactly(OCT_15, OCT_16);
        assertThat(found.reminderMinutesBeforeList()).containsExactly(-60, 10);
        assertThat(jdbc.queryForObject("SELECT title_enc FROM team_time_polls WHERE id = ?", byte[].class, poll.id()))
                .isNotEqualTo("회식".getBytes());
        assertThat(polls.lock(poll.id())).contains(poll);
        assertThat(polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId, TimePollMember::joinedVia, TimePollMember::answer)
                .containsExactly(
                        tuple(creator, TimePollJoinedVia.CREATED, TimePollAnswer.PENDING),
                        tuple(member, TimePollJoinedVia.ASKED, TimePollAnswer.PENDING));
    }

    @Test
    void replacesAPersonsCellsWholesale() {
        TimePoll poll = stored(TimePollDateMode.DATES);
        polls.answer(
                poll.id(), member, TimePollAnswer.AVAILABLE, Set.of(slot(OCT_15, 18, 0), slot(OCT_15, 18, 30)), NOW);
        polls.answer(poll.id(), creator, TimePollAnswer.AVAILABLE, Set.of(slot(OCT_15, 18, 0)), NOW);

        polls.answer(poll.id(), member, TimePollAnswer.AVAILABLE, Set.of(slot(OCT_16, 21, 30)), NOW.plusSeconds(60));

        assertThat(polls.cellsOf(poll.id()).get(member)).containsExactly(slot(OCT_16, 21, 30));
        assertThat(polls.cellsOf(poll.id()).get(creator)).containsExactly(slot(OCT_15, 18, 0));

        polls.answer(poll.id(), member, TimePollAnswer.NONE, Set.of(), NOW.plusSeconds(120));

        assertThat(polls.cellsOf(poll.id())).containsOnlyKeys(creator);
        assertThat(polls.membersOf(poll.id()))
                .extracting(TimePollMember::answer, TimePollMember::answeredAt)
                .containsExactly(
                        tuple(TimePollAnswer.AVAILABLE, NOW), tuple(TimePollAnswer.NONE, NOW.plusSeconds(120)));
        assertThat(polls.pendingFor(member)).isEmpty();
    }

    @Test
    void storesDayCellsForADayPoll() {
        TimePoll poll = save(draft(TimePollDateMode.RANGE, TimePollUnit.DAY));

        polls.answer(poll.id(), member, TimePollAnswer.AVAILABLE, Set.of(TimePollCell.day(OCT_16)), NOW);

        assertThat(polls.find(poll.id()).orElseThrow().days()).containsExactly(OCT_15, OCT_16, OCT_15.plusDays(2));
        assertThat(polls.cellsOf(poll.id()).get(member)).containsExactly(TimePollCell.day(OCT_16));
    }

    @Test
    void closesOnlyAnOpenPollAndListsLivePolls() {
        TimePoll poll = stored(TimePollDateMode.DATES);
        assertThat(polls.pendingFor(member)).extracting(TimePoll::id).containsExactly(poll.id());

        polls.close(poll.id(), TimePollCloseReason.ALL_ANSWERED, NOW);
        polls.close(poll.id(), TimePollCloseReason.EARLY, NOW.plusSeconds(60));

        TimePoll closed = polls.find(poll.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.ALL_ANSWERED);
        assertThat(closed.closedAt()).isEqualTo(NOW);
        assertThat(polls.pendingFor(member)).isEmpty();
        assertThat(polls.ofTeam(team, member, NOW)).extracting(TimePoll::id).containsExactly(poll.id());
        assertThat(polls.ofTeam(team, UUID.randomUUID(), NOW)).isEmpty();

        jdbc.update(
                "UPDATE team_time_polls SET status = 'CANCELED', updated_at = ? WHERE id = ?",
                java.sql.Timestamp.from(NOW.minusSeconds(3600)),
                poll.id());
        assertThat(polls.ofTeam(team, member, NOW.minusSeconds(7200))).hasSize(1);
        assertThat(polls.ofTeam(team, member, NOW)).isEmpty();
    }

    @Test
    void movesTheDeadlineAndRemembersTheReminderOnlyWhileOpen() {
        TimePoll poll = stored(TimePollDateMode.DATES);
        Instant later = NOW.plusSeconds(3600);

        polls.changeDeadline(poll.id(), later, NOW.plusSeconds(60));
        polls.remind(poll.id(), NOW.plusSeconds(120));

        TimePoll found = polls.find(poll.id()).orElseThrow();
        assertThat(found.deadlineAt()).isEqualTo(later);
        assertThat(found.remindedAt()).isEqualTo(NOW.plusSeconds(120));
        assertThat(found.updatedAt()).isEqualTo(NOW.plusSeconds(120));

        polls.close(poll.id(), TimePollCloseReason.EARLY, NOW.plusSeconds(180));
        polls.remind(poll.id(), NOW.plusSeconds(240));
        polls.changeDeadline(poll.id(), NOW.plusSeconds(7200), NOW.plusSeconds(240));

        TimePoll closed = polls.find(poll.id()).orElseThrow();
        assertThat(closed.remindedAt()).isEqualTo(NOW.plusSeconds(120));
        assertThat(closed.deadlineAt()).isEqualTo(later);
    }

    @Test
    void cancelsAnOpenPollWithAClosedTimeAndKeepsAClosedPollsReason() {
        TimePoll open = stored(TimePollDateMode.DATES);
        TimePoll closed = stored(TimePollDateMode.DATES);
        polls.close(closed.id(), TimePollCloseReason.EARLY, NOW);

        polls.cancel(open.id(), NOW.plusSeconds(60));
        polls.cancel(closed.id(), NOW.plusSeconds(60));

        TimePoll canceledOpen = polls.find(open.id()).orElseThrow();
        assertThat(canceledOpen.status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(canceledOpen.closedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(canceledOpen.closeReason()).isNull();
        TimePoll canceledClosed = polls.find(closed.id()).orElseThrow();
        assertThat(canceledClosed.closedAt()).isEqualTo(NOW);
        assertThat(canceledClosed.closeReason()).isEqualTo(TimePollCloseReason.EARLY);
        assertThat(polls.ofTeam(team, member, NOW)).hasSize(2);
        assertThat(polls.ofTeam(team, member, NOW.plusSeconds(61))).isEmpty();
    }

    @Test
    void decidesOnlyAClosedPollAndHidesItFromTheList() {
        TimePoll poll = stored(TimePollDateMode.DATES);
        UUID schedule = schedule(creator);
        polls.decide(poll.id(), schedule, NOW);
        assertThat(polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.OPEN);

        polls.close(poll.id(), TimePollCloseReason.ALL_ANSWERED, NOW);
        polls.decide(poll.id(), schedule, NOW.plusSeconds(60));

        TimePoll decided = polls.find(poll.id()).orElseThrow();
        assertThat(decided.status()).isEqualTo(TimePollStatus.DECIDED);
        assertThat(decided.scheduleId()).isEqualTo(schedule);
        assertThat(decided.decidedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(polls.ofTeam(team, member, NOW)).isEmpty();
        polls.cancel(poll.id(), NOW.plusSeconds(120));
        assertThat(polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.DECIDED);
    }

    @Test
    void refusesRowsThatBreakTheChecks() {
        TimePoll poll = stored(TimePollDateMode.DATES);

        // 칸은 시각이거나 날이거나 하나다.
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO team_time_poll_cells (poll_id, user_id, slot_start, day) VALUES (?, ?, now(), ?)",
                        poll.id(),
                        member,
                        OCT_15))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 물어본 사람이 아니면 칸을 칠할 수 없다.
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO team_time_poll_cells (poll_id, user_id, day) VALUES (?, ?, ?)",
                        poll.id(),
                        UUID.randomUUID(),
                        OCT_15))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 같은 사람의 같은 칸은 하나.
        jdbc.update(
                "INSERT INTO team_time_poll_cells (poll_id, user_id, day) VALUES (?, ?, ?)", poll.id(), member, OCT_15);
        assertThatThrownBy(() -> jdbc.update(
                        "INSERT INTO team_time_poll_cells (poll_id, user_id, day) VALUES (?, ?, ?)",
                        poll.id(),
                        member,
                        OCT_15))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 답했으면 답한 때가 있다.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE team_time_poll_members SET answer = 'AVAILABLE' WHERE poll_id = ? AND user_id = ?",
                        poll.id(),
                        member))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 모으는 중이면 마감한 때가 없고, 마감했으면 있다.
        assertThatThrownBy(() -> jdbc.update("UPDATE team_time_polls SET status = 'CLOSED' WHERE id = ?", poll.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 정함은 일정이 있어야 한다.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE team_time_polls SET status = 'DECIDED', closed_at = now() WHERE id = ?", poll.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 시간대 투표는 가능한 시간이 있어야 한다. 할 일 성격은 받지 않는다.
        assertThatThrownBy(() -> jdbc.update("UPDATE team_time_polls SET window_start = NULL WHERE id = ?", poll.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE team_time_polls SET category_type = 'TODO' WHERE id = ?", poll.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
        // 기간 선택이 아니면 기간이 없다.
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE team_time_polls SET range_start = ?, range_end = ? WHERE id = ?",
                        OCT_15,
                        OCT_16,
                        poll.id()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void dropsAPersonsCellsWhenThePersonIsDeleted() {
        TimePoll poll = stored(TimePollDateMode.DATES);
        polls.answer(poll.id(), member, TimePollAnswer.AVAILABLE, Set.of(slot(OCT_15, 18, 0)), NOW);

        jdbc.update("DELETE FROM users WHERE id = ?", member);

        assertThat(polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .containsExactly(creator);
        assertThat(polls.cellsOf(poll.id())).isEmpty();
    }

    private TimePoll stored(TimePollDateMode mode) {
        return save(draft(mode, TimePollUnit.TIME));
    }

    private TimePoll save(TimePoll poll) {
        polls.create(
                poll,
                List.of(
                        TimePollMember.asked(creator, TimePollJoinedVia.CREATED),
                        TimePollMember.asked(member, TimePollJoinedVia.ASKED)));
        return poll;
    }

    private TimePoll draft(TimePollDateMode mode, TimePollUnit unit) {
        boolean time = unit == TimePollUnit.TIME;
        return TimePoll.create(
                creator,
                team,
                new NewTimePoll(
                        "회식",
                        TeamCategoryType.PLAIN,
                        TeamAudience.ALL,
                        List.of(),
                        null,
                        unit,
                        mode,
                        List.of(OCT_16, OCT_15),
                        OCT_15,
                        OCT_15.plusDays(2),
                        LocalTime.of(18, 0),
                        LocalTime.of(22, 0),
                        time ? 120 : null,
                        time ? null : 2,
                        null,
                        "Asia/Seoul",
                        "강남역",
                        null,
                        List.of(10, -60, 10),
                        TimePollReply.nothingWorks()),
                TeamAudience.ALL,
                true,
                NOW);
    }

    private static TimePollCell slot(LocalDate day, int hour, int minute) {
        return TimePollCell.slot(day.atTime(hour, minute).atZone(SEOUL).toInstant());
    }

    private UUID schedule(UUID owner) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status)
                VALUES (?, ?, ?, now(), 'Asia/Seoul', 'ACTIVE')
                """,
                id,
                owner,
                new byte[] {1});
        return id;
    }

    private UUID user(String nickname) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, nickname + "-" + id);
        return id;
    }
}
