package com.jaeychoi.omnime.infrastructure.persistence.admin.ops;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLink;
import com.jaeychoi.omnime.domain.admin.ops.OpsOperatorLinks;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 운영자 짝 표(ops_operators). 맺기는 관리자 id 위의 UPSERT 한 문장이다 — 짝이 있으면 바꾸고, 그 운영 채널 사용자가 다른 관리자의 짝이면
 * 기본 키에 걸려 아무것도 바뀌지 않는다. 읽고 나서 쓰면 둘이 같은 id를 동시에 맺을 때 틈이 생긴다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcOpsOperatorLinks implements OpsOperatorLinks {

    private static final String ROWS =
            """
            SELECT a.id, a.email, a.role, o.channel_user_ref, o.created_at AS linked_at
              FROM admins a LEFT JOIN ops_operators o ON o.admin_id = a.id
             WHERE a.status = 'ACTIVE' AND a.role IN ('OPERATOR', 'OWNER')
            """;

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<OpsOperatorLink> list() {
        return jdbc.query(ROWS + " ORDER BY lower(a.email)", new MapSqlParameterSource(), (rs, i) -> row(rs));
    }

    @Override
    public Optional<OpsOperatorLink> find(UUID adminId) {
        return jdbc
                .query(ROWS + " AND a.id = :admin", new MapSqlParameterSource("admin", adminId), (rs, i) -> row(rs))
                .stream()
                .findFirst();
    }

    /** 같은 id로 다시 맺으면 아무것도 바꾸지 않는다 — 맺은 때가 그대로 남는다. */
    @Override
    public boolean link(UUID adminId, String channelUserRef, Instant at) {
        try {
            jdbc.update(
                    """
                    INSERT INTO ops_operators (channel_user_ref, admin_id, created_at) VALUES (:ref, :admin, :at)
                    ON CONFLICT (admin_id) DO UPDATE
                       SET channel_user_ref = EXCLUDED.channel_user_ref, created_at = EXCLUDED.created_at
                     WHERE ops_operators.channel_user_ref <> EXCLUDED.channel_user_ref
                    """,
                    new MapSqlParameterSource("ref", channelUserRef)
                            .addValue("admin", adminId)
                            .addValue("at", at.atOffset(ZoneOffset.UTC)));
            return true;
        } catch (DuplicateKeyException takenByAnother) {
            return false;
        }
    }

    @Override
    public Optional<String> unlink(UUID adminId) {
        return jdbc
                .queryForList(
                        "DELETE FROM ops_operators WHERE admin_id = :admin RETURNING channel_user_ref",
                        new MapSqlParameterSource("admin", adminId),
                        String.class)
                .stream()
                .findFirst();
    }

    private static OpsOperatorLink row(ResultSet rs) throws SQLException {
        OffsetDateTime linkedAt = rs.getObject("linked_at", OffsetDateTime.class);
        return new OpsOperatorLink(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                AdminRole.valueOf(rs.getString("role")),
                rs.getString("channel_user_ref"),
                linkedAt == null ? null : linkedAt.toInstant());
    }
}
