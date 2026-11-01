package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.block.BlockPairQueries;
import com.jaeychoi.omnime.infrastructure.persistence.team.VisibleTeams;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 차단하는 두 사람 사이의 일정·요청·조율. 차단하기의 트랜잭션 안에서 돈다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcBlockPairQueries implements BlockPairQueries {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public List<UUID> sharedSchedules(UUID owner, UUID member) {
        return jdbc.queryForList(
                "SELECT s.id FROM schedules s JOIN schedule_members m ON m.schedule_id = s.id AND m.user_id = :member"
                        + " WHERE s.user_id = :owner AND " + VisibleTeams.scheduleShown("s")
                        + " AND s.status <> 'CANCELLED' AND s.deleted_at IS NULL ORDER BY s.start_at, s.id",
                new MapSqlParameterSource("owner", owner).addValue("member", member),
                UUID.class);
    }

    /** 지운 일정의 요청도 닫는다 — 되살려도 차단한 사이의 기다리는 요청이 돌아오지 않게. */
    @Override
    public int closePendingRequestsBetween(UUID a, UUID b, Instant at) {
        return jdbc.update(
                """
                UPDATE team_schedule_requests r SET status = 'CANCELED', decided_at = :at, decided_by = NULL
                  FROM schedules s
                 WHERE s.id = r.schedule_id AND r.status = 'PENDING' AND r.kind IN ('INVITE', 'APPLY')
                   AND ((s.user_id = :a AND r.user_id = :b) OR (s.user_id = :b AND r.user_id = :a))
                """,
                new MapSqlParameterSource("a", a).addValue("b", b).addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public List<UUID> livePollsAsking(UUID creator, UUID member) {
        return jdbc.queryForList(
                """
                SELECT p.id FROM team_time_polls p
                  JOIN team_time_poll_members m ON m.poll_id = p.id AND m.user_id = :member AND m.left_at IS NULL
                 WHERE p.created_by = :creator AND p.status IN ('OPEN', 'CLOSED')
                 ORDER BY p.id
                """,
                new MapSqlParameterSource("creator", creator).addValue("member", member),
                UUID.class);
    }
}
