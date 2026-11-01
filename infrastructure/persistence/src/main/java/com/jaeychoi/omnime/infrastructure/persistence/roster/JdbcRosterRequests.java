package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.roster.request.MemberRequest;
import com.jaeychoi.omnime.domain.roster.request.RequestDay;
import com.jaeychoi.omnime.domain.roster.request.RequestKind;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;
import com.jaeychoi.omnime.support.common.UuidV7;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 신청 저장소. 쓰기는 근무표 잠금 트랜잭션 안에서 불린다 — 같은 연결을 탄다. 날은 지우지 않고 지움 표시만 한다. 하고 싶은 말은 잠가 둔다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosterRequests implements RosterRequests {

    private final NamedParameterJdbcTemplate jdbc;
    private final DataCipher cipher;

    @Override
    public Optional<MemberRequest> find(UUID rosterId, UUID userId) {
        return Optional.ofNullable(read(rosterId, userId).get(userId));
    }

    @Override
    public SubmittedRequests all(UUID rosterId) {
        return SubmittedRequests.of(read(rosterId, null).values());
    }

    /** 근무표의 신청 — {@code userId}가 있으면 그 사람 것만. */
    private Map<UUID, MemberRequest> read(UUID rosterId, UUID userId) {
        MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId).addValue("user", userId);
        String onlyUser = userId == null ? "" : " AND user_id = :user";
        Map<UUID, List<RequestDay>> days = new LinkedHashMap<>();
        jdbc.query(
                "SELECT d.user_id, d.work_date, d.kind, sk.rule_id AS shift_key FROM roster_request_days d"
                        + " LEFT JOIN shift_types sk ON sk.id = d.shift_type_id"
                        + " WHERE d.roster_id = :roster AND d.deleted_at IS NULL"
                        + onlyUser.replace("user_id", "d.user_id")
                        + " ORDER BY d.work_date",
                params,
                rs -> {
                    days.computeIfAbsent(rs.getObject("user_id", UUID.class), any -> new ArrayList<>())
                            .add(new RequestDay(
                                    rs.getObject("work_date", LocalDate.class),
                                    RequestKind.valueOf(rs.getString("kind")),
                                    rs.getString("shift_key")));
                });
        Map<UUID, MemberRequest> found = new LinkedHashMap<>();
        jdbc.query(
                "SELECT * FROM roster_requests WHERE roster_id = :roster" + onlyUser
                        + " ORDER BY submitted_at, user_id",
                params,
                rs -> {
                    UUID user = rs.getObject("user_id", UUID.class);
                    byte[] note = rs.getBytes("note_enc");
                    int desired = rs.getInt("desired_shift_count");
                    found.put(
                            user,
                            new MemberRequest(
                                    user,
                                    days.getOrDefault(user, List.of()),
                                    rs.wasNull() ? null : desired,
                                    note == null ? null : cipher.open(note),
                                    RosterRows.instant(rs, "submitted_at")));
                });
        return found;
    }

    @Override
    public void replace(UUID rosterId, MemberRequest request, Instant now) {
        MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId)
                .addValue("user", request.userId())
                .addValue("desired", request.desiredShiftCount())
                .addValue("note", request.note() == null ? null : cipher.seal(request.note()))
                .addValue("submitted", request.submittedAt().atOffset(ZoneOffset.UTC))
                .addValue("now", now.atOffset(ZoneOffset.UTC));
        jdbc.update(
                """
                INSERT INTO roster_requests (roster_id, user_id, desired_shift_count, note_enc, submitted_at)
                VALUES (:roster, :user, :desired, :note, :submitted)
                ON CONFLICT (roster_id, user_id) DO UPDATE
                   SET desired_shift_count = EXCLUDED.desired_shift_count, note_enc = EXCLUDED.note_enc,
                       submitted_at = EXCLUDED.submitted_at
                """,
                params);
        jdbc.update(
                """
                UPDATE roster_request_days SET deleted_at = :now
                 WHERE roster_id = :roster AND user_id = :user AND deleted_at IS NULL
                """,
                params);
        RosterRuleIds ids = RosterRuleIds.of(jdbc, rosterId);
        MapSqlParameterSource[] inserts = request.days().stream()
                .map(day -> new MapSqlParameterSource("id", UuidV7.generate())
                        .addValue("roster", rosterId)
                        .addValue("user", request.userId())
                        .addValue("date", day.date())
                        .addValue("kind", day.kind().name())
                        .addValue("shift", day.shiftId() == null ? null : ids.shift(day.shiftId()))
                        .addValue("now", now.atOffset(ZoneOffset.UTC)))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(
                """
                INSERT INTO roster_request_days (id, roster_id, user_id, work_date, kind, shift_type_id, created_at)
                VALUES (:id, :roster, :user, :date, :kind, :shift, :now)
                """,
                inserts);
    }

    @Override
    public void withdrawDay(UUID rosterId, UUID userId, LocalDate date, RequestKind kind, Instant now) {
        jdbc.update(
                """
                UPDATE roster_request_days SET deleted_at = :now
                 WHERE roster_id = :roster AND user_id = :user AND work_date = :date AND kind = :kind
                   AND deleted_at IS NULL
                """,
                new MapSqlParameterSource("roster", rosterId)
                        .addValue("user", userId)
                        .addValue("date", date)
                        .addValue("kind", kind.name())
                        .addValue("now", now.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Set<UUID> markReminded(UUID rosterId, LocalDate day, Collection<UUID> userIds, Instant now) {
        Set<UUID> first = new HashSet<>();
        for (UUID userId : userIds) {
            int inserted = jdbc.update(
                    """
                    INSERT INTO roster_request_reminders (roster_id, user_id, remind_date, reminded_at)
                    VALUES (:roster, :user, :day, :now)
                    ON CONFLICT DO NOTHING
                    """,
                    new MapSqlParameterSource("roster", rosterId)
                            .addValue("user", userId)
                            .addValue("day", day)
                            .addValue("now", now.atOffset(ZoneOffset.UTC)));
            if (inserted == 1) {
                first.add(userId);
            }
        }
        return first;
    }
}
