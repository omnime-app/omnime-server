package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.sharing.LastEdit;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * 함께하는 사람 저장소를 실제 Postgres에 건다 — 자리 판정, 각자의 알림, 계열을 나눌 때 옮기기, 그리고 마지막 수정을 적어도
 * 일정 행의 {@code version}이 오르지 않는지(편집 중인 사람이 충돌하지 않게).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcScheduleMembersTest {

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
    private ScheduleOccurrenceOverrideJpaRepository overrideJpaRepository;

    @Autowired
    private ScheduleStepJpaRepository stepJpaRepository;

    @Autowired
    private ScheduleStepCheckJpaRepository stepCheckJpaRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private JpaScheduleRepository schedules;
    private JdbcScheduleMembers members;
    private UUID owner;
    private UUID editor;
    private UUID viewer;

    @BeforeEach
    void setUp() {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        JpaScheduleStepChecks checks = new JpaScheduleStepChecks(stepCheckJpaRepository, scheduleJpaRepository);
        schedules = new JpaScheduleRepository(
                scheduleJpaRepository,
                reminderJpaRepository,
                transactions,
                SchedulePersistenceConfiguration.seriesFollowers(
                        new JpaScheduleOccurrenceOverrides(
                                overrideJpaRepository, scheduleJpaRepository, reminderJpaRepository, transactions),
                        checks));
        members = new JdbcScheduleMembers(new NamedParameterJdbcTemplate(jdbc), transactions);
        owner = user("소유자");
        editor = user("민수");
        viewer = user("수진");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?, ?)", owner, editor, viewer);
    }

    @Test
    void tellsWhoReachesTheScheduleAndHow() {
        Schedule meeting = meeting();
        join(meeting.id(), editor, "EDITOR");

        assertThat(members.accessOf(meeting.id(), owner))
                .contains(new ScheduleAccess(meeting.id(), owner, ScheduleRole.OWNER));
        assertThat(members.accessOf(meeting.id(), editor))
                .contains(new ScheduleAccess(meeting.id(), owner, ScheduleRole.EDITOR));
        assertThat(members.accessOf(meeting.id(), viewer)).as("not a member").isEmpty();
        assertThat(members.accessOf(UUID.randomUUID(), owner))
                .as("no such schedule")
                .isEmpty();
    }

    @Test
    void keepsEachMembersOwnRemindersAndCountsMembers() {
        Schedule meeting = meeting();
        join(meeting.id(), editor, "EDITOR");
        join(meeting.id(), viewer, "VIEWER");

        members.savePreferences(meeting.id(), viewer, null, List.of(30, 10, 30));

        ScheduleMember saved = members.find(meeting.id(), viewer).orElseThrow();
        assertThat(saved.reminderMinutesBeforeList()).containsExactly(10, 30);
        assertThat(saved.role()).isEqualTo(ScheduleRole.VIEWER);
        assertThat(members.find(meeting.id(), editor).orElseThrow().reminderMinutesBeforeList())
                .isEmpty();
        assertThat(members.countsOf(List.of(meeting.id()))).containsEntry(meeting.id(), 2);
        assertThat(members.membersOf(meeting.id()))
                .extracting(ScheduleMember::userId)
                .containsExactly(editor, viewer);
    }

    /** 바뀐 칸 없는 수정 표시는 (일정, 고친 사람)마다 한 줄 — 매일 체크해도 늘지 않고, 마지막 수정은 가장 늦은 때와 사람이다. */
    @Test
    void keepsOneBlankEditMarkPerEditor() {
        Schedule meeting = meeting();
        Instant first = Instant.parse("2026-11-01T00:00:00Z");
        Instant second = Instant.parse("2026-11-02T00:00:00Z");

        members.markEdited(meeting.id(), editor, first);
        members.markEdited(meeting.id(), editor, second);
        members.markEdited(meeting.id(), viewer, first);

        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_edit_history WHERE schedule_id = ? AND changes_enc IS NULL",
                        Long.class,
                        meeting.id()))
                .isEqualTo(2);
        assertThat(members.lastEditOf(meeting.id())).contains(new LastEdit(editor, second));
        members.markEdited(meeting.id(), editor, first);
        assertThat(members.lastEditOf(meeting.id()))
                .as("an older mark never moves the last edit back")
                .contains(new LastEdit(editor, second));
    }

    /** 마지막 수정은 일정 엔티티가 모르는 두 칸에 적는다. 버전이 오르면 편집 중인 사람의 저장이 충돌로 떨어진다. */
    @Test
    void recordsTheLastEditWithoutBumpingTheOptimisticLockVersion() {
        Schedule meeting = meeting();
        long before = version(meeting.id());
        Instant at = Instant.parse("2026-09-26T04:42:00Z");

        members.markEdited(meeting.id(), editor, at);

        assertThat(members.lastEditOf(meeting.id())).contains(new LastEdit(editor, at));
        assertThat(version(meeting.id())).isEqualTo(before);
        Schedule reloaded = schedules
                .update(
                        meeting.id(),
                        owner,
                        current -> current.applying(
                                new ScheduleUpdate("고친 제목", null, null, null, null, null, null, null, null)))
                .orElseThrow();
        assertThat(reloaded.title())
                .as("the owner's next save still goes through")
                .isEqualTo("고친 제목");
        assertThat(members.lastEditOf(meeting.id()))
                .as("a JPA save of the schedule must not wipe the last edit")
                .contains(new LastEdit(editor, at));
    }

    @Test
    void hasNoLastEditUntilSharedContentChanges() {
        assertThat(members.lastEditOf(meeting().id())).isEmpty();
    }

    @Test
    void carriesMembersAndTheirRemindersOverToASplitTail() {
        Schedule meeting = meeting();
        Schedule tail = meeting();
        join(meeting.id(), viewer, "VIEWER");
        members.savePreferences(meeting.id(), viewer, null, List.of(15));

        members.copyMembers(meeting.id(), tail.id());
        members.copyMembers(meeting.id(), tail.id());

        assertThat(members.find(tail.id(), viewer).orElseThrow().reminderMinutesBeforeList())
                .containsExactly(15);
    }

    @Test
    void leavingDropsTheMembersReminders() {
        Schedule meeting = meeting();
        join(meeting.id(), viewer, "VIEWER");
        members.savePreferences(meeting.id(), viewer, null, List.of(15));

        assertThat(members.remove(meeting.id(), viewer)).isTrue();
        assertThat(members.remove(meeting.id(), viewer)).isFalse();
        assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM schedule_member_reminders WHERE schedule_id = ?",
                        Integer.class,
                        meeting.id()))
                .isZero();
    }

    /** 소유자가 일정을 지우면 함께하는 사람에게서도 사라진다. 멤버 줄은 남아 되살리면 그대로 함께한다. */
    @Test
    void closesTheScheduleToItsMembersWhenDeletedButKeepsTheirRows() {
        Schedule meeting = meeting();
        join(meeting.id(), viewer, "VIEWER");

        schedules.deleteById(meeting.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));

        assertThat(members.accessOf(meeting.id(), viewer)).isEmpty();
        assertThat(members.accessOf(meeting.id(), owner)).isEmpty();
        assertThat(members.find(meeting.id(), viewer)).isPresent();
    }

    /** 받은 사람에게는 소유자 종류의 성격만 간다. 종류가 없는 일정은 결과에 없다. */
    @Test
    void readsTheOwnersCategoryTypeOfEachSchedule() {
        Schedule challenge = meeting();
        Schedule plain = meeting();
        UUID category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO schedule_categories (id, user_id, name, color, sort_order, type)"
                        + " VALUES (?, ?, '아침 운동', '#FF0000', 0, 'CHALLENGE')",
                category,
                owner);
        jdbc.update("UPDATE schedules SET category_id = ? WHERE id = ?", category, challenge.id());

        assertThat(members.ownerCategoryTypesOf(List.of(challenge.id(), plain.id())))
                .containsExactly(Map.entry(challenge.id(), "CHALLENGE"));
        assertThat(members.ownerCategoryTypesOf(List.of())).isEmpty();
    }

    /**
     * 남이 글을 쓴 일정 — 남이 소유한 일정, 다른 사람이 고친 기록이 있는 내 일정. 체크만 한 사람(마지막 수정 칸)은 세지 않고, 지운 일정도 본다. Omni의 오염
     * 표시가 이것으로 선다.
     */
    @Test
    void findsSchedulesSomeoneElseWroteIn() {
        Schedule untouched = meeting();
        Schedule checkedByOthers = meeting();
        Schedule editedByOthers = meeting();
        Schedule editedByMe = meeting();
        Schedule deletedAfterAnEdit = meeting();
        join(checkedByOthers.id(), editor, "CHECKER");
        members.markEdited(checkedByOthers.id(), editor, Instant.parse("2026-10-31T00:00:00Z"));
        history(editedByOthers.id(), editor);
        history(editedByMe.id(), owner);
        history(deletedAfterAnEdit.id(), editor);
        schedules.deleteById(deletedAfterAnEdit.id(), ScheduleDeletion.by(owner, ScheduleDeletedVia.APP));
        List<UUID> all = List.of(
                untouched.id(), checkedByOthers.id(), editedByOthers.id(), editedByMe.id(), deletedAfterAnEdit.id());

        assertThat(members.writtenByOthers(owner, all))
                .containsExactlyInAnyOrder(editedByOthers.id(), deletedAfterAnEdit.id());
        assertThat(members.writtenByOthers(editor, List.of(untouched.id(), editedByOthers.id())))
                .as("남이 소유한 일정은 고친 기록과 상관없이 남의 글이다")
                .containsExactlyInAnyOrder(untouched.id(), editedByOthers.id());
        assertThat(members.writtenByOthers(owner, List.of(UUID.randomUUID()))).isEmpty();
        assertThat(members.writtenByOthers(owner, List.of())).isEmpty();
    }

    /** 익명화된 사람의 이름은 싣지 않는다 — "withdrawn-…"을 그리지 않게. */
    @Test
    void namesOnlyPeopleWhoAreNotAnonymized() {
        jdbc.update("UPDATE users SET anonymized_at = NOW() WHERE id = ?", viewer);

        assertThat(members.nicknamesOf(List.of(owner, viewer))).containsOnlyKeys(owner);
    }

    private Schedule meeting() {
        OffsetDateTime startAt = OffsetDateTime.parse("2026-09-28T15:00:00+09:00");
        return schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        "주간 회의", null, startAt, startAt.plusHours(1), false, "Asia/Seoul", null, null, List.of())));
    }

    private void join(UUID scheduleId, UUID userId, String role) {
        jdbc.update(
                "INSERT INTO schedule_members (schedule_id, user_id, role, joined_at) VALUES (?, ?, ?, NOW())",
                scheduleId,
                userId,
                role);
    }

    private void history(UUID scheduleId, UUID editorId) {
        jdbc.update(
                "INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)"
                        + " VALUES (?, ?, ?, 'EDITED', ?, NOW())",
                UUID.randomUUID(),
                scheduleId,
                editorId,
                new byte[] {0});
    }

    private long version(UUID scheduleId) {
        return jdbc.queryForObject("SELECT version FROM schedules WHERE id = ?", Long.class, scheduleId);
    }

    private UUID user(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, name + "-" + id);
        return id;
    }
}
