package com.jaeychoi.omnime.infrastructure.persistence.admin;

import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.admin.report.AdminUserModeration;
import com.jaeychoi.omnime.domain.admin.report.UserModerationCounts;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 회원 상세의 신고·차단 수 — 한 문장. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcUserModerationCounts implements UserModerationCounts {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public AdminUserModeration of(UUID userId) {
        return jdbc.queryForObject(
                """
                SELECT (SELECT count(*) FROM reports WHERE subject_user_id = :user) AS received,
                       (SELECT count(*) FROM reports WHERE subject_user_id = :user AND status = 'PENDING') AS pending,
                       (SELECT count(*) FROM reports WHERE reporter_id = :user) AS submitted,
                       (SELECT count(*) FROM user_blocks WHERE blocker_id = :user) AS blocks_made,
                       (SELECT count(*) FROM user_blocks WHERE blocked_id = :user) AS blocked_by
                """,
                new MapSqlParameterSource("user", userId),
                (rs, i) -> new AdminUserModeration(
                        rs.getLong("received"),
                        rs.getLong("pending"),
                        rs.getLong("submitted"),
                        rs.getLong("blocks_made"),
                        rs.getLong("blocked_by")));
    }
}
