package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

import com.jaeychoi.omnime.domain.assistant.AgentChannel;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnRecord;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCallOutcome;
import com.jaeychoi.omnime.domain.assistant.tool.TurnMeter;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 턴 기록 — 턴 한 줄과 도구 호출 줄, 탈퇴한 회원은 남기지 않고, 보관 기간으로 지운다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class JdbcAgentTurnStoreTest {

    private static final Instant T0 = Instant.parse("2026-11-02T01:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcAgentTurnStore store;

    @BeforeEach
    void setUp() {
        store = new JdbcAgentTurnStore(new NamedParameterJdbcTemplate(jdbc));
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM agent_turns");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void writesTheTurnAndItsToolCalls() {
        UUID user = newUser();
        AgentTurnRecord turn = turn(
                user,
                T0,
                List.of(
                        new TurnMeter.ToolCallMark("guide", "ask_schedule", ToolCallOutcome.OK, 1200),
                        new TurnMeter.ToolCallMark("schedule", "propose_change", ToolCallOutcome.NOT_FOUND, 15)));

        store.save(turn, "agent-schedule-2026-11-01");

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM agent_turns WHERE turn_id = ?", turn.turnId());
        assertThat(row)
                .containsEntry("user_id", user)
                .containsEntry("channel", "APP")
                .containsEntry("routed_agent", "schedule")
                .containsEntry("route_reason", "schedule-direct")
                .containsEntry("latency_ms", 2400L)
                .containsEntry("model_calls", 3)
                .containsEntry("tool_calls", 2)
                .containsEntry("tool_refusals", 1)
                .containsEntry("cost_known", true)
                .containsEntry("outcome", "CARD")
                .containsEntry("prompt_version", "agent-schedule-2026-11-01");
        assertThat((BigDecimal) row.get("cost_usd")).isEqualByComparingTo("0.0042");
        assertThat(jdbc.queryForList(
                        "SELECT seq, agent_key, tool, outcome FROM agent_tool_calls WHERE turn_id = ? ORDER BY seq",
                        turn.turnId()))
                .containsExactly(
                        Map.of("seq", 0, "agent_key", "guide", "tool", "ask_schedule", "outcome", "OK"),
                        Map.of("seq", 1, "agent_key", "schedule", "tool", "propose_change", "outcome", "NOT_FOUND"));
    }

    @Test
    void writesNothingForAWithdrawnMember() {
        UUID user = newUser();
        jdbc.update("UPDATE users SET deleted_at = NOW() WHERE id = ?", user);

        store.save(
                turn(user, T0, List.of(new TurnMeter.ToolCallMark("guide", "list_schedules", ToolCallOutcome.OK, 3))),
                "v");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_turns", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_tool_calls", Integer.class))
                .isZero();
    }

    @Test
    void goesAwayWithTheMember() {
        UUID user = newUser();
        store.save(
                turn(user, T0, List.of(new TurnMeter.ToolCallMark("guide", "list_schedules", ToolCallOutcome.OK, 3))),
                "v");

        jdbc.update("DELETE FROM users WHERE id = ?", user);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_turns", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM agent_tool_calls", Integer.class))
                .isZero();
    }

    /** 도구 호출 줄은 짧게, 턴은 길게 — 턴이 지워지면 그 도구 호출도 함께. */
    @Test
    void prunesToolCallsSoonerThanTurns() {
        UUID user = newUser();
        TurnMeter.ToolCallMark call = new TurnMeter.ToolCallMark("guide", "list_schedules", ToolCallOutcome.OK, 3);
        AgentTurnRecord old = turn(user, T0.minusSeconds(40L * 86400), List.of(call));
        AgentTurnRecord week = turn(user, T0.minusSeconds(10L * 86400), List.of(call));
        AgentTurnRecord fresh = turn(user, T0.minusSeconds(86400), List.of(call));
        store.save(old, "v");
        store.save(week, "v");
        store.save(fresh, "v");

        AgentTurnStore.Pruned pruned = store.prune(T0.minusSeconds(30L * 86400), T0.minusSeconds(7L * 86400));

        assertThat(pruned.turns()).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT turn_id FROM agent_turns", UUID.class))
                .containsExactlyInAnyOrder(week.turnId(), fresh.turnId());
        assertThat(jdbc.queryForList("SELECT turn_id FROM agent_tool_calls", UUID.class))
                .containsExactly(fresh.turnId());
    }

    private static AgentTurnRecord turn(UUID user, Instant started, List<TurnMeter.ToolCallMark> calls) {
        return new AgentTurnRecord(
                UUID.randomUUID(),
                Optional.of(UUID.randomUUID()),
                user,
                AgentChannel.APP,
                "schedule",
                "schedule-direct",
                started,
                2400,
                3,
                new BigDecimal("0.0042"),
                true,
                AgentTurnRecord.Outcome.CARD,
                calls);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "turn-" + id.toString().substring(0, 8));
        return id;
    }
}
