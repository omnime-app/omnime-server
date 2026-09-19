package com.jaeychoi.omnime.infrastructure.persistence.billing;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrant;
import com.jaeychoi.omnime.domain.billing.grant.EntitlementGrantRepository;
import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 관리자가 준 권한. 쓰기는 {@code INSERT ... SELECT}로 <b>살아 있는 회원일 때만</b> 한 행을 만든다 — 먼저 읽어
 * 보고 쓰면 그사이에 탈퇴한 회원에게 권한이 남는다(사용량 초기화와 같은 방식).
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcEntitlementGrantRepository implements EntitlementGrantRepository {

    private static final String COLUMNS =
            "id, user_id, entitlement, starts_at, ends_at, reason, granted_by, revoked_at";

    private final JdbcTemplate jdbc;

    @Override
    public boolean save(EntitlementGrant grant) {
        return jdbc.update(
                        """
                        INSERT INTO entitlement_grants (%s)
                        SELECT ?, id, ?, ?, ?, ?, ?, ? FROM users WHERE id = ? AND deleted_at IS NULL
                        """
                                .formatted(COLUMNS),
                        grant.id(),
                        grant.entitlement().name(),
                        utc(grant.startsAt()),
                        utc(grant.endsAt()),
                        grant.reason(),
                        grant.grantedBy(),
                        utc(grant.revokedAt()),
                        grant.userId())
                > 0;
    }

    @Override
    public List<EntitlementGrant> findAllByUserId(UUID userId) {
        return jdbc.query(
                "SELECT " + COLUMNS + " FROM entitlement_grants WHERE user_id = ? ORDER BY starts_at DESC",
                JdbcEntitlementGrantRepository::map,
                userId);
    }

    @Override
    public boolean revoke(UUID userId, UUID grantId, Instant at) {
        return jdbc.update(
                        "UPDATE entitlement_grants SET revoked_at = ? WHERE id = ? AND user_id = ? AND revoked_at IS NULL",
                        utc(at),
                        grantId,
                        userId)
                > 0;
    }

    private static EntitlementGrant map(ResultSet rs, int row) throws SQLException {
        return new EntitlementGrant(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                Entitlement.valueOf(rs.getString("entitlement")),
                instant(rs, "starts_at"),
                instant(rs, "ends_at"),
                rs.getString("reason"),
                rs.getObject("granted_by", UUID.class),
                instant(rs, "revoked_at"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
