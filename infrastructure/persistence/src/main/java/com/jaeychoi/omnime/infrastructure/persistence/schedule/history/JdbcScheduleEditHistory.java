package com.jaeychoi.omnime.infrastructure.persistence.schedule.history;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditCursor;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditKind;
import com.jaeychoi.omnime.support.common.UuidV7;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 수정 기록. 한 줄을 더하고 새것부터 읽기만 하는 표라 SQL로 쓴다. 일정을 지우면 외래 키가 함께 지운다. 바뀐 칸은 잠가 둔다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcScheduleEditHistory implements ScheduleEditHistory {

    private final NamedParameterJdbcTemplate jdbc;
    /** 바뀐 칸에는 제목·장소·하위 작업 이름이 들어 있다 — 일정의 글처럼 잠가 둔다. */
    private final DataCipher cipher;

    private static final String INSERT =
            """
            INSERT INTO schedule_edit_history (id, schedule_id, editor_id, kind, changes_enc, created_at)
            VALUES (:id, :scheduleId, :editorId, :kind, :changes, :at)
            """;

    @Override
    public void append(ScheduleEditEntry entry) {
        jdbc.update(INSERT, parameters(entry));
    }

    /** 한 문장을 묶음으로 보낸다 — 묶음 만들기가 200줄씩 남긴다. */
    @Override
    public void appendAll(List<ScheduleEditEntry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        jdbc.batchUpdate(INSERT, entries.stream().map(this::parameters).toArray(MapSqlParameterSource[]::new));
    }

    private MapSqlParameterSource parameters(ScheduleEditEntry entry) {
        return new MapSqlParameterSource()
                .addValue("id", entry.id())
                .addValue("scheduleId", entry.scheduleId())
                .addValue("editorId", entry.editorId())
                .addValue("kind", entry.kind().name())
                .addValue("changes", cipher.seal(StoredEditChanges.write(entry.changes())))
                .addValue("at", Timestamp.from(entry.at()));
    }

    @Override
    public List<ScheduleEditEntry> newestFirst(UUID scheduleId, ScheduleEditCursor before, int limit) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("scheduleId", scheduleId).addValue("limit", limit);
        String after = "";
        if (before != null) {
            after = " AND (created_at, id) < (:beforeAt, :beforeId)";
            params.addValue("beforeAt", Timestamp.from(before.at())).addValue("beforeId", before.id());
        }
        return jdbc.query(
                "SELECT id, schedule_id, editor_id, kind, changes_enc, created_at"
                        + " FROM schedule_edit_history WHERE schedule_id = :scheduleId"
                        + after
                        + " ORDER BY created_at DESC, id DESC LIMIT :limit",
                params,
                (rs, rowNum) -> row(rs));
    }

    @Override
    public void copy(UUID fromScheduleId, UUID toScheduleId) {
        List<ScheduleEditEntry> all = jdbc.query(
                "SELECT id, schedule_id, editor_id, kind, changes_enc, created_at"
                        + " FROM schedule_edit_history WHERE schedule_id = :scheduleId ORDER BY created_at, id",
                new MapSqlParameterSource("scheduleId", fromScheduleId),
                (rs, rowNum) -> row(rs));
        for (ScheduleEditEntry entry : all) {
            append(new ScheduleEditEntry(
                    UuidV7.generate(), toScheduleId, entry.editorId(), entry.kind(), entry.at(), entry.changes()));
        }
    }

    private ScheduleEditEntry row(ResultSet rs) throws SQLException {
        return new ScheduleEditEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("schedule_id", UUID.class),
                rs.getObject("editor_id", UUID.class),
                ScheduleEditKind.valueOf(rs.getString("kind")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                StoredEditChanges.read(cipher.open(rs.getBytes("changes_enc"))));
    }
}
