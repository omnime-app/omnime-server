package com.jaeychoi.omnime.infrastructure.persistence.user;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.user.suspension.UserSuspension;
import com.jaeychoi.omnime.domain.user.suspension.UserSuspensions;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 정지 칸 셋을 기본 키로 읽는다. 요청마다 불리므로 한 줄 조회 하나다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcUserSuspensions implements UserSuspensions {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Optional<UserSuspension> of(UUID userId) {
        return jdbc
                .query(
                        """
                        SELECT suspended_at, suspended_until, suspension_reason FROM users
                         WHERE id = :id AND suspended_at IS NOT NULL
                        """,
                        new MapSqlParameterSource("id", userId),
                        (rs, i) -> {
                            OffsetDateTime until = rs.getObject("suspended_until", OffsetDateTime.class);
                            return new UserSuspension(
                                    rs.getObject("suspended_at", OffsetDateTime.class)
                                            .toInstant(),
                                    until == null ? null : until.toInstant(),
                                    rs.getString("suspension_reason"));
                        })
                .stream()
                .findFirst();
    }
}
