package com.jaeychoi.omnime.infrastructure.persistence.interpretation.prompt;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptTemplate;
import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptVersions;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 지시문 판과 켠 기록. 켠 기록은 쌓기만 하고, 열쇠마다 가장 늦은 줄이 지금 판이다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcPromptVersions implements PromptVersions {

    private final NamedParameterJdbcTemplate jdbc;

    /**
     * 한 문장으로 넣거나 덮는다. 글이 같으면 {@code WHERE}가 막아 아무것도 돌아오지 않는다 — 새 줄이면 {@code xmax = 0}이다(PostgreSQL이
     * 넣은 줄과 고친 줄을 가르는 값).
     */
    @Override
    public Registration register(PromptTemplate template, Instant at) {
        List<Boolean> inserted = jdbc.query(
                """
                INSERT INTO ai_prompt_versions
                       (prompt_key, version, schema_version, body, body_sha256, registered_at, updated_at)
                VALUES (:key, :version, :schema, :body, :sha256, :at, :at)
                ON CONFLICT (prompt_key, version) DO UPDATE
                   SET schema_version = EXCLUDED.schema_version, body = EXCLUDED.body,
                       body_sha256 = EXCLUDED.body_sha256, updated_at = EXCLUDED.updated_at
                 WHERE ai_prompt_versions.body_sha256 <> EXCLUDED.body_sha256
                    OR ai_prompt_versions.schema_version <> EXCLUDED.schema_version
                RETURNING (xmax = 0) AS inserted
                """,
                new MapSqlParameterSource("key", template.key())
                        .addValue("version", template.version())
                        .addValue("schema", template.schema())
                        .addValue("body", template.text())
                        .addValue("sha256", template.sha256())
                        .addValue("at", utc(at)),
                (rs, i) -> rs.getBoolean("inserted"));
        if (inserted.isEmpty()) {
            return Registration.SAME;
        }
        return inserted.get(0) ? Registration.NEW : Registration.REPLACED;
    }

    @Override
    public PromptActivation activate(String key, String version, UUID activatedBy, Instant at) {
        PromptActivation activation = new PromptActivation(UuidV7.generate(), key, version, activatedBy, at);
        jdbc.update(
                """
                INSERT INTO ai_prompt_activations (id, prompt_key, version, activated_by, activated_at)
                VALUES (:id, :key, :version, :by, :at)
                """,
                new MapSqlParameterSource("id", activation.id())
                        .addValue("key", key)
                        .addValue("version", version)
                        .addValue("by", activatedBy)
                        .addValue("at", utc(at)));
        return activation;
    }

    @Override
    public List<PromptTemplate> active() {
        return jdbc.query(
                """
                SELECT v.prompt_key, v.version, v.schema_version, v.body
                  FROM (SELECT DISTINCT ON (prompt_key) prompt_key, version
                          FROM ai_prompt_activations
                         ORDER BY prompt_key, activated_at DESC, id DESC) a
                  JOIN ai_prompt_versions v USING (prompt_key, version)
                """,
                new MapSqlParameterSource(),
                (rs, i) -> template(rs));
    }

    @Override
    public Optional<PromptTemplate> find(String key, String version) {
        return jdbc
                .query(
                        """
                        SELECT prompt_key, version, schema_version, body FROM ai_prompt_versions
                         WHERE prompt_key = :key AND version = :version
                        """,
                        new MapSqlParameterSource("key", key).addValue("version", version),
                        (rs, i) -> template(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<StoredPromptVersion> versions() {
        return jdbc.query(
                """
                SELECT prompt_key, version, schema_version, body_sha256, char_length(body) AS length,
                       registered_at, updated_at
                  FROM ai_prompt_versions
                 ORDER BY prompt_key, registered_at, version
                """,
                new MapSqlParameterSource(),
                (rs, i) -> new StoredPromptVersion(
                        rs.getString("prompt_key"),
                        rs.getString("version"),
                        rs.getInt("schema_version"),
                        rs.getString("body_sha256"),
                        rs.getInt("length"),
                        instant(rs, "registered_at"),
                        instant(rs, "updated_at")));
    }

    @Override
    public List<PromptActivation> activations(String key) {
        return jdbc.query(
                """
                SELECT id, prompt_key, version, activated_by, activated_at FROM ai_prompt_activations
                 WHERE prompt_key = :key
                 ORDER BY activated_at DESC, id DESC
                """,
                new MapSqlParameterSource("key", key),
                (rs, i) -> new PromptActivation(
                        rs.getObject("id", UUID.class),
                        rs.getString("prompt_key"),
                        rs.getString("version"),
                        rs.getObject("activated_by", UUID.class),
                        instant(rs, "activated_at")));
    }

    private static PromptTemplate template(ResultSet rs) throws SQLException {
        return new PromptTemplate(
                rs.getString("prompt_key"), rs.getString("version"), rs.getInt("schema_version"), rs.getString("body"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant at) {
        return at.atOffset(ZoneOffset.UTC);
    }
}
