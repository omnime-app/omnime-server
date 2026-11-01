package com.jaeychoi.omnime.infrastructure.persistence.assistant;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnRecord;
import com.jaeychoi.omnime.domain.assistant.conversation.AgentTurnStore;
import com.jaeychoi.omnime.domain.assistant.tool.TurnMeter;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 에이전트 턴 기록. 턴 한 줄은 {@code INSERT ... SELECT}로 <b>살아 있는 회원일 때만</b> 만든다(사용량 장부와 같다) — 턴이 도는 사이에
 * 탈퇴한 회원의 줄은 남지 않는다. 턴 줄이 생겼을 때만 도구 호출 줄을 묶어 넣는다. 도구 호출의 부른 때는 턴 시작으로 적는다(보관 정리용).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAgentTurnStore implements AgentTurnStore {

    private static final String INSERT_TURN =
            """
            INSERT INTO agent_turns (turn_id, request_id, user_id, channel, routed_agent, route_reason, started_at,
                                     latency_ms, model_calls, tool_calls, tool_refusals, cost_usd, cost_known,
                                     outcome, prompt_version)
            SELECT :turnId, :requestId, id, :channel, :agent, :reason, :startedAt, :latencyMs, :modelCalls,
                   :toolCalls, :toolRefusals, :cost, :costKnown, :outcome, :promptVersion
              FROM users WHERE id = :userId AND deleted_at IS NULL
            ON CONFLICT (turn_id) DO NOTHING
            """;

    private static final String INSERT_TOOL_CALL =
            """
            INSERT INTO agent_tool_calls (turn_id, seq, agent_key, tool, outcome, latency_ms, called_at)
            VALUES (:turnId, :seq, :agent, :tool, :outcome, :latencyMs, :calledAt)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void save(AgentTurnRecord turn, String promptVersion) {
        Timestamp started = Timestamp.from(turn.startedAt());
        int inserted = jdbc.update(
                INSERT_TURN,
                new MapSqlParameterSource()
                        .addValue("turnId", turn.turnId())
                        .addValue("requestId", turn.requestId().orElse(null))
                        .addValue("userId", turn.userId())
                        .addValue("channel", turn.channel().name())
                        .addValue("agent", turn.agentKey())
                        .addValue("reason", turn.routeReason())
                        .addValue("startedAt", started)
                        .addValue("latencyMs", turn.latencyMs())
                        .addValue("modelCalls", turn.modelCalls())
                        .addValue("toolCalls", turn.toolCallCount())
                        .addValue("toolRefusals", turn.toolRefusals())
                        .addValue("cost", turn.cost())
                        .addValue("costKnown", turn.costKnown())
                        .addValue("outcome", turn.outcome().name())
                        .addValue("promptVersion", promptVersion == null ? "" : promptVersion));
        if (inserted == 0 || turn.toolCalls().isEmpty()) {
            return;
        }
        List<MapSqlParameterSource> rows = new ArrayList<>();
        int seq = 0;
        for (TurnMeter.ToolCallMark call : turn.toolCalls()) {
            rows.add(new MapSqlParameterSource()
                    .addValue("turnId", turn.turnId())
                    .addValue("seq", seq++)
                    .addValue("agent", call.agentKey())
                    .addValue("tool", call.tool())
                    .addValue("outcome", call.outcome().name())
                    .addValue("latencyMs", call.latencyMs())
                    .addValue("calledAt", started));
        }
        jdbc.batchUpdate(INSERT_TOOL_CALL, rows.toArray(MapSqlParameterSource[]::new));
    }

    @Override
    public Pruned prune(Instant turnsBefore, Instant toolCallsBefore) {
        int toolCalls = jdbc.update(
                "DELETE FROM agent_tool_calls WHERE called_at < :before",
                new MapSqlParameterSource("before", Timestamp.from(toolCallsBefore)));
        int turns = jdbc.update(
                "DELETE FROM agent_turns WHERE started_at < :before",
                new MapSqlParameterSource("before", Timestamp.from(turnsBefore)));
        return new Pruned(turns, toolCalls);
    }
}
