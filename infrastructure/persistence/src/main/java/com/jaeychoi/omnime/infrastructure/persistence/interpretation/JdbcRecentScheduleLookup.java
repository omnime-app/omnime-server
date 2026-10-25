package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationOrigin;
import com.jaeychoi.omnime.domain.interpretation.ai.RecentScheduleLookup;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * "그거·방금 만든 일정"이 가리킬 최근 일정. 일정({@code schedules})과 해석 기록({@code interpretations},
 * {@code interpretation_targets})을 함께 봐야 해서 SQL 한 문장으로 읽는다.
 *
 * <p><b>"AI가 손댄 때"는 근삿값이다.</b> AI가 만든 일정은 {@code interpretation_id}가 있고 만든 때가 곧 그때다. AI가 바꾼
 * 일정은 수락된 변경 제안이 가리킨 일정이고, 수락한 때가 따로 남지 않아 일정의 {@code updated_at}(마지막으로 고친 때)으로
 * 본다 — 예전에 AI가 바꾼 일정을 방금 손으로 고쳤어도 여기 든다. 그 경우도 "방금 손댄 일정"이라 짚는 것이 틀리지 않고,
 * 어차피 확인을 받는다.
 *
 * <p>몇 건만 읽는다. 쓰는 것은 가장 최근 하나이고, 나머지는 그 하나가 지금 대상이 될 수 없을 때(장소 조건 등)의 여분이다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRecentScheduleLookup implements RecentScheduleLookup {

    /** 한 번에 읽는 수. 가장 최근 것이 걸러질 때를 위한 여분이다. */
    private static final int LIMIT = 5;

    private final JdbcTemplate jdbc;

    // CALENDAR-TABLES-LEGACY: 읽기 전용을 source = 'IMPORTED'로 가른다 — A2에서 schedules.read_only로
    // 바꾼다(calendar-tables-redesign-2026-10-26)
    @Override
    public List<UUID> appliedByAiSince(UUID userId, InterpretationOrigin origin, OffsetDateTime since) {
        String room = origin == null || origin.room() == null || origin.room().isBlank() ? null : origin.room();
        StringBuilder sql = new StringBuilder(
                """
                SELECT s.id FROM schedules s
                WHERE s.user_id = ?
                  AND s.status = 'ACTIVE'
                  AND s.source <> 'IMPORTED'
                  AND s.updated_at >= ?
                  AND (
                        (s.interpretation_id IS NOT NULL AND s.created_at >= ?)
                        OR EXISTS (
                            SELECT 1 FROM interpretation_targets t
                            JOIN interpretations i ON i.id = t.interpretation_id
                            WHERE t.schedule_id = s.id
                              AND i.user_id = s.user_id
                              AND i.type = 'UPDATE'
                              AND i.status = 'ACCEPTED'
                        )
                  )
                """);
        List<Object> arguments = new ArrayList<>(List.of(userId, since, since));
        // 메신저의 한 방에서 온 요청이면 그 방에서 온 일정만. 다른 방의 대화가 만든 일정을 "그거"로 짚지 않는다.
        if (room != null) {
            sql.append(" AND s.source_platform = ? AND s.source_room_id = ?");
            arguments.add(origin.platform());
            arguments.add(room);
        }
        sql.append(" ORDER BY s.updated_at DESC, s.id DESC LIMIT ").append(LIMIT);
        return jdbc.query(sql.toString(), (rs, rowNumber) -> rs.getObject(1, UUID.class), arguments.toArray());
    }

    // CALENDAR-TABLES-LEGACY: 읽기 전용을 source = 'IMPORTED'로 가른다 — A2에서 schedules.read_only로
    // 바꾼다(calendar-tables-redesign-2026-10-26)
    @Override
    public List<UUID> changedSince(UUID userId, OffsetDateTime since) {
        return jdbc.query(
                """
                SELECT s.id FROM schedules s
                WHERE s.user_id = ?
                  AND s.status = 'ACTIVE'
                  AND s.source <> 'IMPORTED'
                  AND s.updated_at >= ?
                ORDER BY s.updated_at DESC, s.id DESC
                LIMIT %d
                """
                        .formatted(LIMIT),
                (rs, rowNumber) -> rs.getObject(1, UUID.class),
                userId,
                since);
    }

    /**
     * 그 계열에서 {@code since} 뒤에 바꾼 회차 예외 중 가장 최근 것의 원래 날짜. 회차 예외를 쓰면 계열의 {@code updated_at}도
     * 오르므로 계열은 {@link #changedSince}에 이미 걸려 있다 — 여기서는 그중 어느 회차였는지를 본다.
     */
    @Override
    public Optional<LocalDate> occurrenceChangedSince(
            UUID userId, UUID scheduleId, OffsetDateTime since, boolean includeCancelled) {
        return jdbc
                .query(
                        """
                        SELECT o.occurrence_date FROM schedule_occurrence_overrides o
                        WHERE o.schedule_id = ?
                          AND o.user_id = ?
                          AND o.updated_at >= ?
                          AND (? OR NOT o.cancelled)
                        ORDER BY o.updated_at DESC, o.occurrence_date DESC
                        LIMIT 1
                        """,
                        (rs, rowNumber) -> rs.getObject(1, LocalDate.class),
                        scheduleId,
                        userId,
                        since,
                        includeCancelled)
                .stream()
                .findFirst();
    }
}
