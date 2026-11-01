package com.jaeychoi.omnime.infrastructure.persistence.support;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.support.reply.KnownNames;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 이 사용자에게 보이는 다른 회원의 닉네임 — 같은 모임, 함께 보는 일정(지운 일정은 앱에서도 보이지 않으므로 뺀다), 차단(어느 쪽이든). 사용자에게 가는 글에 이 이름이 나오면 다른 회원의
 * 정보가 섞인 것으로 보고 막는다. 본인 닉네임은 넣지 않는다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcKnownNames implements KnownNames {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public Set<String> othersVisibleTo(UUID userId) {
        return new LinkedHashSet<>(jdbc.queryForList(
                """
                SELECT DISTINCT u.nickname FROM users u
                 WHERE u.id <> :me AND u.nickname IS NOT NULL AND u.id IN (
                       SELECT other.user_id FROM team_members mine
                         JOIN team_members other ON other.team_id = mine.team_id AND other.left_at IS NULL
                         JOIN teams t ON t.id = mine.team_id AND t.deleted_at IS NULL
                        WHERE mine.user_id = :me AND mine.left_at IS NULL
                       UNION
                       SELECT m.user_id FROM schedules s
                         JOIN schedule_members m ON m.schedule_id = s.id
                        WHERE s.deleted_at IS NULL
                          AND (s.user_id = :me OR s.id IN (SELECT mine.schedule_id FROM schedule_members mine WHERE mine.user_id = :me))
                       UNION
                       SELECT s.user_id FROM schedules s
                        WHERE s.deleted_at IS NULL
                          AND s.id IN (SELECT mine.schedule_id FROM schedule_members mine WHERE mine.user_id = :me)
                       UNION
                       SELECT blocked_id FROM user_blocks WHERE blocker_id = :me
                       UNION
                       SELECT blocker_id FROM user_blocks WHERE blocked_id = :me)
                """,
                new MapSqlParameterSource("me", userId),
                String.class));
    }
}
