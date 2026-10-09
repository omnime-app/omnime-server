package com.jaeychoi.omnime.infrastructure.persistence.schedule.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditCursor;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditField;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditKind;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditValue;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

/**
 * 수정 기록 저장소를 실제 Postgres에 건다 — 바뀐 칸의 왕복(시각의 오프셋까지), 잠긴 채 들어가는지, 새것부터·커서, 나눈 뒷부분으로 옮기기,
 * 그리고 일정을 지우면 기록도 지워지는지.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcScheduleEditHistoryTest {

    private static final Instant T0 = Instant.parse("2026-10-09T03:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataCipher cipher;

    private JdbcScheduleEditHistory history;
    private UUID owner;
    private UUID schedule;

    @BeforeEach
    void setUp() {
        history = new JdbcScheduleEditHistory(new NamedParameterJdbcTemplate(jdbc), cipher);
        owner = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", owner, "민지-" + owner);
        schedule = schedule();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM schedules WHERE user_id = ?", owner);
        jdbc.update("DELETE FROM users WHERE id = ?", owner);
    }

    @Test
    void roundTripsTheChangesSealed() {
        OffsetDateTime start = OffsetDateTime.parse("2026-10-12T10:00:00+09:00");
        List<ScheduleEditChange> changes = List.of(
                new ScheduleEditChange(
                        ScheduleEditField.TITLE, ScheduleEditValue.title("주간 회의"), ScheduleEditValue.title("회의 4시로")),
                new ScheduleEditChange(ScheduleEditField.TIME, time(start), time(start.plusHours(6))),
                new ScheduleEditChange(ScheduleEditField.NOTES, null, null),
                new ScheduleEditChange(
                        ScheduleEditField.PARTICIPANTS_CAN_EDIT,
                        ScheduleEditValue.participantsCanEdit(false),
                        ScheduleEditValue.participantsCanEdit(true)),
                new ScheduleEditChange(
                        ScheduleEditField.OCCURRENCE,
                        new ScheduleEditValue(
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                LocalDate.of(2026, 10, 19),
                                null),
                        new ScheduleEditValue(
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                LocalDate.of(2026, 10, 19),
                                true)));
        ScheduleEditEntry entry = ScheduleEditEntry.edited(schedule, owner, T0, changes);

        history.append(entry);

        assertThat(history.newestFirst(schedule, null, 10)).containsExactly(entry);
        byte[] stored = jdbc.queryForObject(
                "SELECT changes_enc FROM schedule_edit_history WHERE id = ?", byte[].class, entry.id());
        assertThat(new String(stored, StandardCharsets.UTF_8)).doesNotContain("회의 4시로");
    }

    @Test
    void readsNewestFirstAndContinuesFromACursor() {
        ScheduleEditEntry created = ScheduleEditEntry.created(schedule, owner, T0);
        ScheduleEditEntry first = titled(T0.plusSeconds(60), "a");
        ScheduleEditEntry second = titled(T0.plusSeconds(120), "b");
        List.of(created, first, second).forEach(history::append);

        List<ScheduleEditEntry> page = history.newestFirst(schedule, null, 2);

        assertThat(page).containsExactly(second, first);
        assertThat(history.newestFirst(schedule, ScheduleEditCursor.after(first), 2))
                .containsExactly(created);
    }

    @Test
    void copiesTheHistoryToTheTailOfASplitSeries() {
        history.append(ScheduleEditEntry.created(schedule, owner, T0));
        UUID tail = schedule();

        history.copy(schedule, tail);

        assertThat(history.newestFirst(tail, null, 10)).singleElement().satisfies(entry -> {
            assertThat(entry.kind()).isEqualTo(ScheduleEditKind.CREATED);
            assertThat(entry.editorId()).isEqualTo(owner);
            assertThat(entry.at()).isEqualTo(T0);
        });
    }

    @Test
    void deletesTheHistoryWithTheSchedule() {
        history.append(ScheduleEditEntry.created(schedule, owner, T0));
        history.append(titled(T0.plusSeconds(60), "a"));

        jdbc.update("DELETE FROM schedules WHERE id = ?", schedule);

        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM schedule_edit_history WHERE schedule_id = ?", Integer.class, schedule))
                .isZero();
    }

    private ScheduleEditEntry titled(Instant at, String title) {
        return ScheduleEditEntry.edited(
                schedule,
                owner,
                at,
                List.of(new ScheduleEditChange(
                        ScheduleEditField.TITLE, ScheduleEditValue.title("x"), ScheduleEditValue.title(title))));
    }

    private static ScheduleEditValue time(OffsetDateTime start) {
        return new ScheduleEditValue(
                null, null, start, start.plusHours(1), false, "Asia/Seoul", null, null, null, null, null, null, null);
    }

    private UUID schedule() {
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
}
