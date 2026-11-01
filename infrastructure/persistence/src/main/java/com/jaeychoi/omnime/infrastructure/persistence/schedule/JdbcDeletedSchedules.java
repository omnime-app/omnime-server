package com.jaeychoi.omnime.infrastructure.persistence.schedule;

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
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedule;
import com.jaeychoi.omnime.domain.schedule.deletion.DeletedSchedules;
import com.jaeychoi.omnime.domain.schedule.deletion.RestoreOutcome;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 지운 일정. 엔티티가 지운 행을 보지 않으므로({@code @SQLRestriction}) SQL로 읽고 잠긴 칸은 여기서 푼다. 되살릴 수 있게 지운 소유자의
 * 것만 읽는다. 돌아갈 모임이 없는 모임 일정은 목록에서 빼고, 한 건 읽기는 그 까닭을 싣는다. 모임 일정이거나 멤버 줄이 남아 있으면
 * 되살릴 때 다른 사람에게도 닿는다고 싣는다 — 지워도 멤버 줄은 남아 함께 돌아온다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcDeletedSchedules implements DeletedSchedules {

    private static final String COLUMNS =
            "SELECT id, user_id, title_enc, location_enc, start_at, end_at, all_day, recurrence_rule, deleted_at,"
                    + " deleted_via, NOT " + ScheduleDeletionSql.TEAM_AVAILABLE + " AS team_unavailable,"
                    + " (EXISTS (SELECT 1 FROM team_schedules ts WHERE ts.schedule_id = schedules.id) OR EXISTS (SELECT 1 FROM schedule_members m WHERE m.schedule_id = schedules.id))"
                    + " AS reaches_others"
                    + " FROM schedules WHERE user_id = :ownerId AND deleted_at IS NOT NULL AND "
                    + ScheduleDeletionSql.RESTORABLE;

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    @Override
    public List<DeletedSchedule> recentOf(UUID ownerId, Instant since, int limit) {
        return jdbc.query(
                COLUMNS + " AND " + ScheduleDeletionSql.TEAM_AVAILABLE
                        + " AND deleted_at > :since ORDER BY deleted_at DESC, id DESC LIMIT :limit",
                new MapSqlParameterSource("ownerId", ownerId)
                        .addValue("since", since.atOffset(ZoneOffset.UTC))
                        .addValue("limit", limit),
                (rs, rowNum) -> row(rs));
    }

    @Override
    public Optional<DeletedSchedule> find(UUID ownerId, UUID scheduleId) {
        return jdbc
                .query(
                        COLUMNS + " AND id = :id",
                        new MapSqlParameterSource("ownerId", ownerId).addValue("id", scheduleId),
                        (rs, rowNum) -> row(rs))
                .stream()
                .findFirst();
    }

    @Override
    public RestoreOutcome restore(UUID ownerId, UUID scheduleId) {
        // 잠금을 잊은 길과 겹쳐 커밋에서 제약 트리거가 거절하면(같은 날 같은 시간대) 미리 본 것과 같은 결과로 알린다.
        try {
            return transactions.execute(status -> new ScheduleDeletionSql(jdbc).restore(ownerId, scheduleId));
        } catch (RuntimeException refused) {
            if (ShiftDayConflict.isShiftDay(refused)) {
                return RestoreOutcome.SHIFT_TAKEN;
            }
            throw refused;
        }
    }

    private DeletedSchedule row(ResultSet rs) throws SQLException {
        String recurrence = rs.getString("recurrence_rule");
        return new DeletedSchedule(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                open(rs.getBytes("title_enc")),
                rs.getObject("start_at", OffsetDateTime.class),
                rs.getObject("end_at", OffsetDateTime.class),
                rs.getBoolean("all_day"),
                open(rs.getBytes("location_enc")),
                recurrence != null && !"NONE".equals(recurrence),
                rs.getObject("deleted_at", OffsetDateTime.class).toInstant(),
                ScheduleDeletedVia.valueOf(rs.getString("deleted_via")),
                rs.getBoolean("team_unavailable"),
                rs.getBoolean("reaches_others"));
    }

    private String open(byte[] sealed) {
        return sealed == null ? null : cipher.open(sealed);
    }
}
