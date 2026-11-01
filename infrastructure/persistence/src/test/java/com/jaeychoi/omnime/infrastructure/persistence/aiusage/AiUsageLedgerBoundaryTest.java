package com.jaeychoi.omnime.infrastructure.persistence.aiusage;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCaller;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 사용량 장부를 실제 스키마에 건다. "살아 있는 회원일 때만 쓴다"는 판정이 SQL 한 문장에 들어 있다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
class AiUsageLedgerBoundaryTest {

    private static final Instant CALLED_AT = Instant.parse("2026-09-28T01:00:00Z");
    private static final String PROMPT = "schedule-changes-2026-09-24";

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private JdbcAiUsageLedger ledger;

    @BeforeEach
    void setUp() {
        ledger = new JdbcAiUsageLedger(jdbc);
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM ai_usage_records");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void writesTokensAndTheReportedCost() {
        UUID userId = newUser();

        ledger.record(entry(userId, new AiUsage(1904, 62, 1024, 0, true, new BigDecimal("0.000364"))));

        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM ai_usage_records WHERE user_id = ?", userId);
        assertThat(row)
                .containsEntry("prompt", PROMPT)
                .containsEntry("model", "openai/gpt-4.1-mini")
                .containsEntry("input_tokens", 1904)
                .containsEntry("output_tokens", 62)
                .containsEntry("cached_input_tokens", 1024)
                .containsEntry("reasoning_tokens", 0);
        assertThat((BigDecimal) row.get("cost_usd")).isEqualByComparingTo("0.000364");
    }

    /** 에이전트가 부른 줄은 에이전트와 턴을 단다 — 비용을 에이전트별·턴별로 가른다. 해석 길 줄은 비어 있다. */
    @Test
    void writesTheAgentAndTurnWhenGiven() {
        UUID userId = newUser();
        UUID turnId = UUID.randomUUID();

        ledger.record(new AiUsageEntry(
                new AiCaller(userId, PROMPT, false, "schedule", turnId),
                "openai/gpt-4.1-mini",
                AiUsage.unreported(),
                CALLED_AT));
        ledger.record(entry(userId, AiUsage.unreported()));

        assertThat(jdbc.queryForList(
                        "SELECT agent_key, turn_id FROM ai_usage_records WHERE user_id = ? ORDER BY agent_key NULLS LAST",
                        userId))
                .extracting(row -> row.get("agent_key"), row -> row.get("turn_id"))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("schedule", turnId),
                        org.assertj.core.groups.Tuple.tuple(null, null));
    }

    /** 알려 주지 않은 비용을 0으로 적으면 공짜 호출과 섞인다. */
    @Test
    void leavesAnUnreportedCostEmpty() {
        UUID userId = newUser();

        ledger.record(entry(userId, new AiUsage(1900, 40, 0, 0, false, BigDecimal.ZERO)));

        assertThat(jdbc.queryForObject(
                        "SELECT cost_usd FROM ai_usage_records WHERE user_id = ?", BigDecimal.class, userId))
                .isNull();
    }

    @Test
    void writesNothingForAWithdrawnMember() {
        UUID userId = newUser();
        jdbc.update("UPDATE users SET deleted_at = NOW() WHERE id = ?", userId);

        ledger.record(entry(userId, AiUsage.unreported()));

        assertThat(countFor(userId)).isZero();
    }

    @Test
    void goesAwayWithTheMember() {
        UUID userId = newUser();
        ledger.record(entry(userId, AiUsage.unreported()));

        jdbc.update("DELETE FROM users WHERE id = ?", userId);

        assertThat(countFor(userId)).isZero();
    }

    private static AiUsageEntry entry(UUID userId, AiUsage usage) {
        return new AiUsageEntry(new AiCaller(userId, PROMPT), "openai/gpt-4.1-mini", usage, CALLED_AT);
    }

    private int countFor(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM ai_usage_records WHERE user_id = ?", Integer.class, userId);
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO users (id, timezone, nickname) VALUES (?, 'Asia/Seoul', ?)",
                id,
                "usage-" + id.toString().substring(0, 8));
        return id;
    }
}
