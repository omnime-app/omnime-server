package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspension;
import com.jaeychoi.omnime.domain.admin.suspension.AdminUserSuspensions;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 정지 칸 셋. 거는 일도 푸는 일도 조건부 UPDATE 한 문장이다 — 탈퇴한 사람(deleted_at)에게는 걸지 않는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcAdminUserSuspensions implements AdminUserSuspensions {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public boolean suspend(UUID userId, Instant at, Instant until, String reason) {
        return jdbc.update(
                        """
                        UPDATE users SET suspended_at = :at, suspended_until = :until, suspension_reason = :reason
                         WHERE id = :id AND deleted_at IS NULL
                        """,
                        new MapSqlParameterSource("id", userId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC))
                                .addValue("until", until == null ? null : until.atOffset(ZoneOffset.UTC))
                                .addValue("reason", reason))
                > 0;
    }

    @Override
    public boolean lift(UUID userId) {
        return jdbc.update(
                        """
                        UPDATE users SET suspended_at = NULL, suspended_until = NULL, suspension_reason = NULL
                         WHERE id = :id AND suspended_at IS NOT NULL
                        """,
                        new MapSqlParameterSource("id", userId))
                > 0;
    }

    @Override
    public Optional<AdminUserSuspension> of(UUID userId) {
        return jdbc
                .query(
                        """
                        SELECT suspended_at, suspended_until, suspension_reason,
                               (suspended_until IS NULL OR suspended_until > now()) AS active
                          FROM users WHERE id = :id AND suspended_at IS NOT NULL
                        """,
                        new MapSqlParameterSource("id", userId),
                        (rs, i) -> {
                            OffsetDateTime until = rs.getObject("suspended_until", OffsetDateTime.class);
                            return new AdminUserSuspension(
                                    rs.getObject("suspended_at", OffsetDateTime.class)
                                            .toInstant(),
                                    until == null ? null : until.toInstant(),
                                    rs.getString("suspension_reason"),
                                    rs.getBoolean("active"));
                        })
                .stream()
                .findFirst();
    }
}
