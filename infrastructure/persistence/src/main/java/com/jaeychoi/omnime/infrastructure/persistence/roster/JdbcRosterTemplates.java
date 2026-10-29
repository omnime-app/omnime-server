package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplates;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 근무 규칙 표. 이름은 잠그고, 규칙 덩어리는 jsonb로 둔다. 지운 행({@code deleted_at})은 어디에서도 읽지 않는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosterTemplates implements RosterTemplates {

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public void insert(RosterTemplate template) {
        jdbc.update(
                """
                INSERT INTO roster_templates (id, team_id, name_enc, body, body_version, created_by, created_at, updated_at)
                VALUES (:id, :team, :name, CAST(:body AS jsonb), :version, :by, :created, :updated)
                """,
                params(template)
                        .addValue("team", template.teamId())
                        .addValue("by", template.createdBy())
                        .addValue("created", template.createdAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<RosterTemplate> find(UUID teamId, UUID templateId) {
        return jdbc
                .query(
                        "SELECT * FROM roster_templates WHERE id = :id AND team_id = :team AND deleted_at IS NULL",
                        new MapSqlParameterSource("id", templateId).addValue("team", teamId),
                        (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<RosterTemplate> listByTeam(UUID teamId) {
        return jdbc.query(
                """
                SELECT * FROM roster_templates WHERE team_id = :team AND deleted_at IS NULL
                 ORDER BY created_at, id
                """,
                new MapSqlParameterSource("team", teamId),
                (rs, i) -> row(rs));
    }

    @Override
    public boolean update(RosterTemplate template) {
        return jdbc.update(
                        """
                        UPDATE roster_templates
                           SET name_enc = :name, body = CAST(:body AS jsonb), body_version = :version, updated_at = :updated
                         WHERE id = :id AND team_id = :team AND deleted_at IS NULL
                        """,
                        params(template).addValue("team", template.teamId()))
                == 1;
    }

    @Override
    public boolean softDelete(UUID teamId, UUID templateId, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_templates SET deleted_at = :now, updated_at = :now
                         WHERE id = :id AND team_id = :team AND deleted_at IS NULL
                        """,
                        new MapSqlParameterSource("id", templateId)
                                .addValue("team", teamId)
                                .addValue("now", now.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    private MapSqlParameterSource params(RosterTemplate template) {
        return new MapSqlParameterSource("id", template.id())
                .addValue("name", cipher.seal(template.name()))
                .addValue("body", RuleBookJson.write(template.body()))
                .addValue("version", template.body().version())
                .addValue("updated", template.updatedAt().atOffset(ZoneOffset.UTC));
    }

    private RosterTemplate row(ResultSet rs) throws SQLException {
        return new RosterTemplate(
                rs.getObject("id", UUID.class),
                rs.getObject("team_id", UUID.class),
                cipher.open(rs.getBytes("name_enc")),
                RuleBookJson.read(rs.getString("body")),
                rs.getObject("created_by", UUID.class),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "updated_at"));
    }
}
