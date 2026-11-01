package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.roster.ask.AskStatus;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsks;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 물어보기 저장소. 답은 대기 중일 때만 쓰는 조건부 쓰기다. 지운 근무표의 물어보기는 근무표 쪽이 막는다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosterAsks implements RosterAsks {

    private static final String SELECT =
            "SELECT a.*, " + RosterRows.CELL_KEYS + " FROM roster_asks a" + RosterRows.cellKeysJoin("a");

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void insert(RosterAsk ask) {
        RosterRuleIds ids = RosterRuleIds.of(jdbc, ask.rosterId());
        jdbc.update(
                """
                INSERT INTO roster_asks
                    (id, roster_id, user_id, work_date, shift_type_id, position_id, status, asked_by, created_at, responded_at)
                VALUES (:id, :roster, :user, :date, :shift, :position, :status, :by, :created, :responded)
                """,
                new MapSqlParameterSource("id", ask.id())
                        .addValue("roster", ask.rosterId())
                        .addValue("user", ask.userId())
                        .addValue("date", ask.date())
                        .addValue("shift", ids.shift(ask.shiftId()))
                        .addValue("position", ids.position(ask.positionId()))
                        .addValue("status", ask.status().name())
                        .addValue("by", ask.askedBy())
                        .addValue("created", ask.createdAt().atOffset(ZoneOffset.UTC))
                        .addValue(
                                "responded",
                                ask.respondedAt() == null
                                        ? null
                                        : ask.respondedAt().atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Optional<RosterAsk> find(UUID askId) {
        return jdbc
                .query(SELECT + " WHERE a.id = :id", new MapSqlParameterSource("id", askId), (rs, i) -> ask(rs))
                .stream()
                .findFirst();
    }

    @Override
    public Optional<RosterAsk> pending(UUID rosterId, UUID userId, LocalDate date, String shiftId) {
        return jdbc
                .query(
                        SELECT + " WHERE a.roster_id = :roster AND a.user_id = :user AND a.work_date = :date"
                                + " AND a.shift_type_id = :shift AND a.status = 'PENDING'",
                        new MapSqlParameterSource("roster", rosterId)
                                .addValue("user", userId)
                                .addValue("date", date)
                                .addValue(
                                        "shift",
                                        RosterRuleIds.of(jdbc, rosterId).shiftOrNull(shiftId)),
                        (rs, i) -> ask(rs))
                .stream()
                .findFirst();
    }

    @Override
    public List<RosterAsk> listByRoster(UUID rosterId) {
        return jdbc.query(
                SELECT + " WHERE a.roster_id = :roster ORDER BY a.created_at DESC, a.id DESC",
                new MapSqlParameterSource("roster", rosterId),
                (rs, i) -> ask(rs));
    }

    @Override
    public boolean answer(UUID askId, AskStatus status, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_asks SET status = :status, responded_at = :now
                         WHERE id = :id AND status = 'PENDING'
                        """,
                        new MapSqlParameterSource("id", askId)
                                .addValue("status", status.name())
                                .addValue("now", now.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    private static RosterAsk ask(ResultSet rs) throws SQLException {
        return new RosterAsk(
                rs.getObject("id", UUID.class),
                rs.getObject("roster_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getObject("work_date", LocalDate.class),
                rs.getString("shift_key"),
                rs.getString("position_key"),
                AskStatus.valueOf(rs.getString("status")),
                rs.getObject("asked_by", UUID.class),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "responded_at"));
    }
}
