package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.reply.ReporterMessages;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 신고 하나에 말 하나. 다시 적으려 하면 처음 것을 둔다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcReporterMessages implements ReporterMessages {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void record(UUID reportId, String body, Instant at) {
        jdbc.update(
                """
                INSERT INTO reporter_messages (report_id, body, created_at) VALUES (:report, :body, :at)
                ON CONFLICT (report_id) DO NOTHING
                """,
                new MapSqlParameterSource("report", reportId)
                        .addValue("body", body)
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }
}
