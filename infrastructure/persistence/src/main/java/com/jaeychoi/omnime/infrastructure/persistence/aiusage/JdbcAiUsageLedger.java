package com.jaeychoi.omnime.infrastructure.persistence.aiusage;

import java.time.ZoneOffset;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageEntry;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsageLedger;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 사용량 장부. 쓰기는 {@code INSERT ... SELECT}로 <b>살아 있는 회원일 때만</b> 한 줄을 만든다 — 해석이
 * 도는 사이에 탈퇴한 회원의 줄은 남지 않는다(탈퇴하면 이 표도 함께 지워진다).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAiUsageLedger implements AiUsageLedger {

    private final JdbcTemplate jdbc;

    @Override
    public void record(AiUsageEntry entry) {
        AiUsage usage = entry.usage();
        jdbc.update(
                """
                INSERT INTO ai_usage_records (id, user_id, prompt, automatic, model, input_tokens, output_tokens,
                                              cached_input_tokens, reasoning_tokens, cost_usd, called_at,
                                              agent_key, turn_id)
                SELECT ?, id, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ? FROM users WHERE id = ? AND deleted_at IS NULL
                """,
                UuidV7.generate(entry.calledAt()),
                entry.caller().prompt(),
                entry.caller().automatic(),
                entry.model(),
                usage.inputTokens(),
                usage.outputTokens(),
                usage.cachedInputTokens(),
                usage.reasoningTokens(),
                usage.costReported() ? usage.costUsd() : null,
                entry.calledAt().atOffset(ZoneOffset.UTC),
                entry.caller().agentKey(),
                entry.caller().turnId(),
                entry.caller().userId());
    }
}
