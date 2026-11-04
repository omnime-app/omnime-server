package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwaps;
import com.jaeychoi.omnime.domain.roster.swap.SwapCell;
import com.jaeychoi.omnime.domain.roster.swap.SwapInvitee;
import com.jaeychoi.omnime.domain.roster.swap.SwapKind;
import com.jaeychoi.omnime.domain.roster.swap.SwapStatus;
import com.jaeychoi.omnime.support.common.crypto.DataCipher;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기 저장소. 상태 바꾸기는 지금 상태일 때만 쓰는 조건부 쓰기다. "한 근무에 열린 요청 하나"는 근무표 잠금 안에서 요청을 만드는
 * 쪽이 본다(RequestRosterSwap의 SHIFT_BUSY, 재설계 5-4 — 칸에 상태를 복사해 두던 is_open과 부분 고유 색인은 지웠다). 하고 싶은 말은 잠가 둔다.
 * 지운 근무표의 요청은 근무표 쪽이 막는다. 대신할 사람 찾기의 맡기·답·모임장에게 알리기도 지금 상태일 때만 쓴다.
 *
 * <p>사람은 회원 번호로 적는다(요청한 사람·상대·물은 사람·걸린 칸·알린 근무) — 근무 바꾸기는 회원끼리만 한다. 걸린 칸과 알린 근무는 근무표
 * 칸을 가리키므로 도메인에는 근무 멤버 번호로 내고, 읽고 쓸 때 요청의 근무표 회원 줄(roster_member_accounts)로 옮긴다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosterSwaps implements RosterSwaps {

    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final DataCipher cipher;

    /** 요청 줄과 걸린 칸을 한 트랜잭션에 넣는다(부르는 쪽의 트랜잭션이 있으면 그것을 탄다). */
    @Override
    public void insert(RosterSwap swap) {
        transactions.executeWithoutResult(status -> insertRows(swap));
    }

    private void insertRows(RosterSwap swap) {
        jdbc.update(
                """
                INSERT INTO roster_swaps
                    (id, roster_id, kind, requester_id, target_id, status, message_enc, deadline, owner_approval, forced,
                     accepted_at, decided_by, decided_at, applied_revision, draft_kept, closed_reason, owner_alerted_at,
                     created_at, updated_at)
                VALUES (:id, :roster, :kind, :requester, :target, :status, :message, :deadline, :approval, :forced,
                        :accepted, :decidedBy, :decidedAt, :revision, :kept, :reason, :alerted, :created, :updated)
                """,
                params(swap)
                        .addValue("roster", swap.rosterId())
                        .addValue("kind", swap.kind().name())
                        .addValue("requester", swap.requesterId())
                        .addValue("message", swap.message() == null ? null : cipher.seal(swap.message()))
                        .addValue("deadline", swap.deadline().atOffset(ZoneOffset.UTC))
                        .addValue("approval", swap.ownerApproval())
                        .addValue("alerted", at(swap.ownerAlertedAt()))
                        .addValue("created", swap.createdAt().atOffset(ZoneOffset.UTC)));
        RosterRuleIds ids = RosterRuleIds.of(jdbc, swap.rosterId());
        MapSqlParameterSource[] cells = swap.cells().stream()
                .map(cell -> new MapSqlParameterSource("swap", swap.id())
                        .addValue("roster", swap.rosterId())
                        .addValue("side", cell.side().name())
                        .addValue("member", cell.memberId())
                        .addValue("date", cell.date())
                        .addValue("shift", ids.shift(cell.shiftId()))
                        .addValue("position", ids.position(cell.positionId())))
                .toArray(MapSqlParameterSource[]::new);
        // 칸의 사람은 근무 멤버 번호로 오고 표에는 회원 번호로 적는다(근무 바꾸기는 회원끼리만). 회원 줄이 없으면 줄이 빠지므로 센다.
        int[] written = jdbc.batchUpdate(
                """
                INSERT INTO roster_swap_cells (swap_id, side, user_id, work_date, shift_type_id, position_id)
                SELECT :swap, :side, ma.user_id, :date, :shift, :position
                  FROM roster_member_accounts ma
                 WHERE ma.roster_id = :roster AND ma.member_id = :member
                """,
                cells);
        if (java.util.Arrays.stream(written).sum() != cells.length) {
            throw new IllegalStateException("roster swap " + swap.id() + " names a member without an account");
        }
    }

    @Override
    public Optional<RosterSwap> find(UUID swapId) {
        return select("WHERE s.id = :id", new MapSqlParameterSource("id", swapId)).stream()
                .findFirst();
    }

    @Override
    public List<RosterSwap> listByRoster(UUID rosterId, Set<SwapStatus> statuses) {
        MapSqlParameterSource params = new MapSqlParameterSource("roster", rosterId);
        String where = "WHERE s.roster_id = :roster";
        if (!statuses.isEmpty()) {
            where += " AND s.status IN (:statuses)";
            params.addValue("statuses", statuses.stream().map(SwapStatus::name).collect(Collectors.toSet()));
        }
        return select(where + " ORDER BY s.created_at DESC, s.id DESC", params);
    }

    @Override
    public Map<UUID, Integer> pendingApprovals(Collection<UUID> rosterIds) {
        Map<UUID, Integer> counts = new HashMap<>();
        if (rosterIds.isEmpty()) {
            return counts;
        }
        jdbc.query(
                """
                SELECT roster_id, COUNT(*) AS pending FROM roster_swaps
                 WHERE roster_id IN (:rosters) AND status = 'PENDING_APPROVAL'
                 GROUP BY roster_id
                """,
                new MapSqlParameterSource("rosters", Set.copyOf(rosterIds)),
                rs -> {
                    counts.put(rs.getObject("roster_id", UUID.class), rs.getInt("pending"));
                });
        return counts;
    }

    @Override
    public boolean replace(RosterSwap next, SwapStatus expected) {
        return jdbc.update(
                        """
                        UPDATE roster_swaps
                           SET status = :status, target_id = :target, forced = :forced, accepted_at = :accepted,
                               decided_by = :decidedBy, decided_at = :decidedAt, applied_revision = :revision,
                               draft_kept = :kept, closed_reason = :reason, updated_at = :updated
                         WHERE id = :id AND status = :expected
                        """,
                        params(next).addValue("expected", expected.name()))
                == 1;
    }

    /** 아직 PENDING_ACCEPT이고 맡은 사람이 없을 때만 — 근무표 잠금이 이미 줄을 세우지만 조건이 한 번 더 막는다. */
    @Override
    public boolean take(UUID swapId, UUID takerId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE roster_swaps SET target_id = :taker, updated_at = :at
                         WHERE id = :id AND kind = 'OPEN_CALL' AND status = 'PENDING_ACCEPT' AND target_id IS NULL
                        """,
                        new MapSqlParameterSource("id", swapId)
                                .addValue("taker", takerId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public void invite(UUID swapId, Collection<UUID> userIds) {
        MapSqlParameterSource[] rows = userIds.stream()
                .map(userId -> new MapSqlParameterSource("swap", swapId).addValue("user", userId))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("INSERT INTO roster_swap_invitees (swap_id, user_id) VALUES (:swap, :user)", rows);
    }

    @Override
    public Map<UUID, List<SwapInvitee>> invitees(Collection<UUID> swapIds) {
        Map<UUID, List<SwapInvitee>> found = new HashMap<>();
        if (swapIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                "SELECT * FROM roster_swap_invitees WHERE swap_id IN (:ids) ORDER BY swap_id, user_id",
                new MapSqlParameterSource("ids", Set.copyOf(swapIds)),
                rs -> {
                    found.computeIfAbsent(rs.getObject("swap_id", UUID.class), any -> new ArrayList<>())
                            .add(new SwapInvitee(
                                    rs.getObject("user_id", UUID.class),
                                    SwapInvitee.Answer.valueOf(rs.getString("answer")),
                                    RosterRows.instant(rs, "answered_at")));
                });
        return found;
    }

    @Override
    public boolean decline(UUID swapId, UUID userId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE roster_swap_invitees SET answer = 'DECLINED', answered_at = :at
                         WHERE swap_id = :swap AND user_id = :user AND answer = 'NONE'
                        """,
                        new MapSqlParameterSource("swap", swapId)
                                .addValue("user", userId)
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public boolean alertOwner(UUID swapId, Instant at) {
        return jdbc.update(
                        """
                        UPDATE roster_swaps SET owner_alerted_at = :at, updated_at = :at
                         WHERE id = :id AND kind = 'OPEN_CALL' AND target_id IS NULL
                           AND status IN ('DECLINED', 'EXPIRED') AND owner_alerted_at IS NULL
                        """,
                        new MapSqlParameterSource("id", swapId).addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public Map<CellKey, UUID> swappedCells(UUID rosterId) {
        Map<CellKey, UUID> found = new HashMap<>();
        jdbc.query(
                """
                SELECT c.member_id, c.work_date, sk.rule_id AS shift_key, c.swap_id
                  FROM roster_cells c
                  JOIN rosters r ON r.id = c.roster_id
                  JOIN shift_types sk ON sk.id = c.shift_type_id
                 WHERE c.roster_id = :roster AND c.retired_at IS NULL AND c.swap_id IS NOT NULL AND r.deleted_at IS NULL
                """,
                new MapSqlParameterSource("roster", rosterId),
                rs -> {
                    found.put(
                            new CellKey(
                                    rs.getObject("member_id", UUID.class),
                                    rs.getObject("work_date", LocalDate.class),
                                    rs.getString("shift_key")),
                            rs.getObject("swap_id", UUID.class));
                });
        return found;
    }

    /** 열린 줄의 부분 색인({@code idx_roster_swaps_open_deadline})을 탄다. */
    @Override
    public List<UUID> rostersWithExpiredSwaps(Instant now, UUID after, int limit) {
        return jdbc.queryForList(
                """
                SELECT DISTINCT s.roster_id FROM roster_swaps s JOIN rosters r ON r.id = s.roster_id
                 WHERE s.status IN ('PENDING_ACCEPT', 'PENDING_APPROVAL') AND s.deadline <= :now
                   AND r.deleted_at IS NULL AND (CAST(:after AS UUID) IS NULL OR s.roster_id > :after)
                 ORDER BY s.roster_id LIMIT :limit
                """,
                new MapSqlParameterSource("now", now.atOffset(ZoneOffset.UTC))
                        .addValue("after", after)
                        .addValue("limit", limit),
                UUID.class);
    }

    @Override
    public boolean markOwnerAlerted(UUID rosterId, CellKey cell, Instant at) {
        return jdbc.update(
                        """
                        INSERT INTO roster_swap_shift_alerts (roster_id, user_id, work_date, shift_type_id, alerted_at)
                        SELECT :roster, ma.user_id, :date, :shift, :at
                          FROM roster_member_accounts ma
                         WHERE ma.roster_id = :roster AND ma.member_id = :member
                        ON CONFLICT (roster_id, user_id, work_date, shift_type_id) DO NOTHING
                        """,
                        alertParams(
                                        rosterId,
                                        cell,
                                        RosterRuleIds.of(jdbc, rosterId).shift(cell.shiftId()))
                                .addValue("at", at.atOffset(ZoneOffset.UTC)))
                == 1;
    }

    @Override
    public Optional<Instant> ownerAlertedAt(UUID rosterId, CellKey cell) {
        return jdbc
                .query(
                        """
                        SELECT a.alerted_at FROM roster_swap_shift_alerts a
                          JOIN roster_member_accounts ma ON ma.roster_id = a.roster_id AND ma.user_id = a.user_id
                         WHERE a.roster_id = :roster AND ma.member_id = :member AND a.work_date = :date
                           AND a.shift_type_id = :shift
                        """,
                        alertParams(
                                rosterId, cell, RosterRuleIds.of(jdbc, rosterId).shiftOrNull(cell.shiftId())),
                        (rs, i) -> RosterRows.instant(rs, "alerted_at"))
                .stream()
                .findFirst();
    }

    /** 알린 근무 — 칸 열쇠는 근무 멤버 번호로 오고 표에는 회원 번호로 적는다(회원 줄로 옮긴다). */
    private static MapSqlParameterSource alertParams(UUID rosterId, CellKey cell, UUID shiftTypeId) {
        return new MapSqlParameterSource("roster", rosterId)
                .addValue("member", cell.memberId())
                .addValue("date", cell.date())
                .addValue("shift", shiftTypeId);
    }

    /** 바뀌는 칸들 — 넣기와 조건부 쓰기가 같이 쓴다. */
    private static MapSqlParameterSource params(RosterSwap swap) {
        return new MapSqlParameterSource("id", swap.id())
                .addValue("target", swap.targetId())
                .addValue("status", swap.status().name())
                .addValue("forced", swap.forced())
                .addValue("accepted", at(swap.acceptedAt()))
                .addValue("decidedBy", swap.decidedBy())
                .addValue("decidedAt", at(swap.decidedAt()))
                .addValue("revision", swap.appliedRevision())
                .addValue("kept", swap.draftKept())
                .addValue(
                        "reason",
                        swap.closedReason() == null ? null : swap.closedReason().name())
                .addValue("updated", swap.updatedAt().atOffset(ZoneOffset.UTC));
    }

    private static Object at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private List<RosterSwap> select(String where, MapSqlParameterSource params) {
        Map<UUID, Row> rows = new LinkedHashMap<>();
        jdbc.query("SELECT s.* FROM roster_swaps s " + where, params, rs -> {
            rows.put(rs.getObject("id", UUID.class), row(rs));
        });
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<SwapCell>> cells = new HashMap<>();
        // 칸의 사람은 표에 회원 번호로 있고 도메인에는 근무 멤버 번호로 낸다 — 요청의 근무표 회원 줄로 옮긴다.
        jdbc.query(
                "SELECT c.*, ma.member_id, " + RosterRows.CELL_KEYS + " FROM roster_swap_cells c"
                        + " JOIN roster_swaps w ON w.id = c.swap_id"
                        + " JOIN roster_member_accounts ma ON ma.roster_id = w.roster_id AND ma.user_id = c.user_id"
                        + RosterRows.cellKeysJoin("c")
                        + " WHERE c.swap_id IN (:ids) ORDER BY c.side",
                new MapSqlParameterSource("ids", rows.keySet()),
                rs -> {
                    cells.computeIfAbsent(rs.getObject("swap_id", UUID.class), any -> new ArrayList<>())
                            .add(new SwapCell(
                                    SwapCell.Side.valueOf(rs.getString("side")),
                                    rs.getObject("member_id", UUID.class),
                                    rs.getObject("work_date", LocalDate.class),
                                    rs.getString("shift_key"),
                                    rs.getString("position_key")));
                });
        return rows.values().stream()
                .map(row -> row.toSwap(cells.getOrDefault(row.id(), List.of())))
                .toList();
    }

    /** 칸을 붙이기 전의 요청 줄. */
    private record Row(
            UUID id,
            UUID rosterId,
            SwapKind kind,
            UUID requesterId,
            UUID targetId,
            SwapStatus status,
            String message,
            Instant deadline,
            boolean ownerApproval,
            boolean forced,
            Instant acceptedAt,
            UUID decidedBy,
            Instant decidedAt,
            Integer appliedRevision,
            boolean draftKept,
            RosterSwap.ClosedReason closedReason,
            Instant ownerAlertedAt,
            Instant createdAt,
            Instant updatedAt) {

        RosterSwap toSwap(List<SwapCell> cells) {
            return new RosterSwap(
                    id,
                    rosterId,
                    kind,
                    requesterId,
                    targetId,
                    status,
                    message,
                    deadline,
                    ownerApproval,
                    forced,
                    acceptedAt,
                    decidedBy,
                    decidedAt,
                    appliedRevision,
                    draftKept,
                    closedReason,
                    ownerAlertedAt,
                    createdAt,
                    updatedAt,
                    cells);
        }
    }

    private Row row(ResultSet rs) throws SQLException {
        byte[] message = rs.getBytes("message_enc");
        String reason = rs.getString("closed_reason");
        return new Row(
                rs.getObject("id", UUID.class),
                rs.getObject("roster_id", UUID.class),
                SwapKind.valueOf(rs.getString("kind")),
                rs.getObject("requester_id", UUID.class),
                rs.getObject("target_id", UUID.class),
                SwapStatus.valueOf(rs.getString("status")),
                message == null ? null : cipher.open(message),
                RosterRows.instant(rs, "deadline"),
                rs.getBoolean("owner_approval"),
                rs.getBoolean("forced"),
                RosterRows.instant(rs, "accepted_at"),
                rs.getObject("decided_by", UUID.class),
                RosterRows.instant(rs, "decided_at"),
                rs.getObject("applied_revision", Integer.class),
                rs.getBoolean("draft_kept"),
                reason == null ? null : RosterSwap.ClosedReason.valueOf(reason),
                RosterRows.instant(rs, "owner_alerted_at"),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "updated_at"));
    }
}
