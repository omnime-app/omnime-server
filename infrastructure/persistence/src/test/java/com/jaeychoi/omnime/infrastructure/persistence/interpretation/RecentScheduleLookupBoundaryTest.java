package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/**
 * "그거·방금 만든 일정"이 짚을 최근 일정을 실제 스키마에서 고르는지. 창(30분·하루), 최근 순, 같은 방, 지운 일정과
 * 가져온 일정 빼기를 본다. 시각은 행에 직접 적어 시계에 기대지 않는다.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class RecentScheduleLookupBoundaryTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-09-24T12:00:00+09:00");
    private static final OffsetDateTime AI_SINCE = NOW.minusMinutes(30);
    private static final OffsetDateTime EDIT_SINCE = NOW.minusDays(1);

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcRecentScheduleLookup recent;
    private UUID userId;

    @BeforeEach
    void setUp() {
        recent = new JdbcRecentScheduleLookup(jdbc);
        userId = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", userId, "재영-" + userId);
    }

    @Test
    void picksWhatAnAiProposalCreatedWithinTheWindowNewestFirst() {
        UUID older = schedule(NOW.minusMinutes(20), NOW.minusMinutes(20), "MANUAL", null, null);
        attachCreatingProposal(older);
        UUID newer = schedule(NOW.minusMinutes(5), NOW.minusMinutes(5), "MANUAL", null, null);
        attachCreatingProposal(newer);
        UUID tooOld = schedule(NOW.minusMinutes(45), NOW.minusMinutes(45), "MANUAL", null, null);
        attachCreatingProposal(tooOld);
        schedule(NOW.minusMinutes(1), NOW.minusMinutes(1), "MANUAL", null, null);

        assertThat(recent.appliedByAiSince(userId, InterpretationOrigin.direct(), AI_SINCE))
                .as("손으로 만든 것과 30분 넘은 것은 빠진다")
                .containsExactly(newer, older);
    }

    @Test
    void countsWhatAnAcceptedChangeTouchedRecently() {
        UUID changed = schedule(NOW.minusDays(3), NOW.minusMinutes(10), "MANUAL", null, null);
        UUID proposal = proposal("UPDATE", "ACCEPTED");
        jdbc.update(
                "INSERT INTO interpretation_targets (interpretation_id, schedule_id, position) VALUES (?, ?, 0)",
                proposal,
                changed);
        UUID pendingTarget = schedule(NOW.minusDays(3), NOW.minusMinutes(3), "MANUAL", null, null);
        jdbc.update(
                "INSERT INTO interpretation_targets (interpretation_id, schedule_id, position) VALUES (?, ?, 0)",
                proposal("UPDATE", "PENDING"),
                pendingTarget);

        assertThat(recent.appliedByAiSince(userId, InterpretationOrigin.direct(), AI_SINCE))
                .as("수락하지 않은 제안의 대상은 AI가 손댄 것이 아니다")
                .containsExactly(changed);
    }

    @Test
    void aMessengerRequestOnlyLooksAtItsOwnRoom() {
        UUID sameRoom = schedule(NOW.minusMinutes(10), NOW.minusMinutes(10), "AI", "slack", "C-TEAM");
        attachCreatingProposal(sameRoom);
        UUID otherRoom = schedule(NOW.minusMinutes(2), NOW.minusMinutes(2), "AI", "slack", "C-OTHER");
        attachCreatingProposal(otherRoom);

        assertThat(recent.appliedByAiSince(userId, InterpretationOrigin.of("slack", "C-TEAM"), AI_SINCE))
                .containsExactly(sameRoom);
        assertThat(recent.appliedByAiSince(userId, InterpretationOrigin.direct(), AI_SINCE))
                .as("방이 없는 요청은 가리지 않는다")
                .containsExactly(otherRoom, sameRoom);
    }

    @Test
    void picksWhatWasCreatedOrEditedWithinADayNewestFirst() {
        UUID edited = schedule(NOW.minusDays(10), NOW.minusHours(2), "MANUAL", null, null);
        UUID created = schedule(NOW.minusHours(5), NOW.minusHours(5), "MANUAL", null, null);
        schedule(NOW.minusDays(2), NOW.minusDays(2), "MANUAL", null, null);

        assertThat(recent.changedSince(userId, EDIT_SINCE)).containsExactly(edited, created);
    }

    @Test
    void leavesOutDeletedAndImportedSchedulesAndOtherPeople() {
        UUID kept = schedule(NOW.minusHours(1), NOW.minusHours(1), "MANUAL", null, null);
        UUID deleted = schedule(NOW.minusMinutes(30), NOW.minusMinutes(30), "MANUAL", null, null);
        jdbc.update("UPDATE schedules SET status = 'CANCELLED' WHERE id = ?", deleted);
        schedule(NOW.minusMinutes(20), NOW.minusMinutes(20), "IMPORTED", "naver-booking", null);
        UUID stranger = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", stranger, "남-" + stranger);
        UUID strangers = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO schedules (id, user_id, title_enc, start_at, timezone, status, source, created_at, updated_at)
                VALUES (?, ?, '\\x01'::bytea, ?, 'Asia/Seoul', 'ACTIVE', 'MANUAL', ?, ?)""",
                strangers,
                stranger,
                NOW,
                NOW.minusMinutes(1),
                NOW.minusMinutes(1));

        assertThat(recent.changedSince(userId, EDIT_SINCE)).containsExactly(kept);
    }

    /**
     * 그 계열에서 창 안에 이 회차만 바꾼 가장 최근 회차. 지운 회차는 변경 제안에는 빼고(옮길 수 없다) 취소 제안에는 넣는다.
     * 창 밖의 것은 보지 않는다.
     */
    @Test
    void findsTheOccurrenceChangedMostRecentlyWithinTheWindow() {
        UUID weekly = schedule(NOW.minusDays(30), NOW.minusMinutes(2), "MANUAL", null, null);
        override(weekly, java.time.LocalDate.of(2026, 9, 21), false, NOW.minusDays(3));
        override(weekly, java.time.LocalDate.of(2026, 9, 28), false, NOW.minusHours(2));
        override(weekly, java.time.LocalDate.of(2026, 10, 5), true, NOW.minusMinutes(2));

        assertThat(recent.occurrenceChangedSince(userId, weekly, EDIT_SINCE, false))
                .contains(java.time.LocalDate.of(2026, 9, 28));
        assertThat(recent.occurrenceChangedSince(userId, weekly, EDIT_SINCE, true))
                .contains(java.time.LocalDate.of(2026, 10, 5));
        assertThat(recent.occurrenceChangedSince(userId, weekly, NOW.minusMinutes(1), true))
                .isEmpty();
    }

    private void override(UUID scheduleId, java.time.LocalDate date, boolean cancelled, OffsetDateTime updatedAt) {
        jdbc.update(
                """
                INSERT INTO schedule_occurrence_overrides
                    (schedule_id, occurrence_date, user_id, cancelled, title_enc, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                scheduleId,
                date,
                userId,
                cancelled,
                cancelled ? null : new byte[] {1, 1, 2, 3},
                updatedAt);
    }

    private UUID schedule(
            OffsetDateTime createdAt, OffsetDateTime updatedAt, String source, String platform, String room) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO schedules (
                    id, user_id, title_enc, start_at, timezone, status, source, source_platform, source_room_id,
                    created_at, updated_at)
                VALUES (?, ?, '\\x01'::bytea, ?, 'Asia/Seoul', 'ACTIVE', ?, ?, ?, ?, ?)""",
                id,
                userId,
                NOW.plusDays(1),
                source,
                platform,
                room,
                createdAt,
                updatedAt);
        return id;
    }

    /** AI 제안이 만든 일정으로 만든다 — 일정이 그 해석을 가리킨다. */
    private void attachCreatingProposal(UUID scheduleId) {
        jdbc.update(
                "UPDATE schedules SET interpretation_id = ? WHERE id = ?", proposal("CREATE", "ACCEPTED"), scheduleId);
    }

    private UUID proposal(String type, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO interpretations (id, user_id, type, status, confidence) VALUES (?, ?, ?, ?, 0.9)",
                id,
                userId,
                type,
                status);
        return id;
    }
}
