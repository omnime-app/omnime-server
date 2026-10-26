package com.jaeychoi.omnime.infrastructure.persistence.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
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

import com.jaeychoi.omnime.domain.integration.calendar.disconnect.CalendarSyncState;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 끄기 세대가 마이그레이션이 만든 표와 맞물리는지 — 없으면 비어 있고, 올릴 때마다 1씩 오르며, 사용자·제공자마다 따로다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcCalendarSyncStateRepositoryTest {

    private static final String APPLE = "apple_local";
    private static final Instant FIRST = Instant.parse("2026-09-27T00:00:00Z");
    private static final Instant SECOND = Instant.parse("2026-09-28T09:30:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcCalendarSyncStateRepository states;
    private UUID userId;
    private UUID otherUserId;

    @BeforeEach
    void setUp() {
        states = new JdbcCalendarSyncStateRepository(new NamedParameterJdbcTemplate(jdbc));
        userId = user();
        otherUserId = user();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", userId, otherUserId);
    }

    @Test
    void isEmptyUntilSyncIsTurnedOffOnce() {
        assertThat(states.find(userId, APPLE)).isEmpty();
    }

    @Test
    void advancesByOneEachTimeAndKeepsTheLatestTime() {
        assertThat(states.advance(userId, APPLE, FIRST)).isEqualTo(new CalendarSyncState(userId, APPLE, 1, FIRST));
        assertThat(states.advance(userId, APPLE, SECOND)).isEqualTo(new CalendarSyncState(userId, APPLE, 2, SECOND));

        assertThat(states.find(userId, APPLE)).contains(new CalendarSyncState(userId, APPLE, 2, SECOND));
    }

    @Test
    void keepsEachAccountAndProviderApart() {
        states.advance(userId, APPLE, FIRST);

        assertThat(states.find(otherUserId, APPLE)).isEmpty();
        assertThat(states.find(userId, "google_calendar")).isEmpty();
    }

    /** 옛 표(calendar_sync_states)에도 같은 세대가 비친다 — 1.11.x 서버로 되돌려도 다른 기기가 끈 것을 알아본다. */
    @Test
    void mirrorsTheGenerationIntoTheOldTable() {
        states.advance(userId, APPLE, FIRST);
        states.advance(userId, APPLE, SECOND);

        assertThat(jdbc.queryForObject(
                        "SELECT generation FROM calendar_sync_states WHERE user_id = ? AND provider_key = ?",
                        Long.class,
                        userId,
                        APPLE))
                .isEqualTo(2L);
    }

    /** 탈퇴가 아니라 사용자 행이 지워지면 함께 지워진다. */
    @Test
    void goesAwayWithTheUser() {
        states.advance(otherUserId, APPLE, FIRST);

        jdbc.update("DELETE FROM users WHERE id = ?", otherUserId);

        assertThat(states.find(otherUserId, APPLE)).isEmpty();
    }

    private UUID user() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nickname, timezone) VALUES (?, ?, 'Asia/Seoul')", id, "사용자-" + id);
        return id;
    }
}
