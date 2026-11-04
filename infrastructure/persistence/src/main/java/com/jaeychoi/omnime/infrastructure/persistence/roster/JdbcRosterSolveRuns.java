package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.rules.ConditionType;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCell;
import com.jaeychoi.omnime.domain.roster.solve.CandidateCharacter;
import com.jaeychoi.omnime.domain.roster.solve.CandidateScores;
import com.jaeychoi.omnime.domain.roster.solve.ConflictCondition;
import com.jaeychoi.omnime.domain.roster.solve.RosterCandidate;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRun;
import com.jaeychoi.omnime.domain.roster.solve.RosterSolveRuns;
import com.jaeychoi.omnime.domain.roster.solve.RunStatus;
import com.jaeychoi.omnime.domain.roster.solve.RunTrigger;
import com.jaeychoi.omnime.domain.roster.solve.SlotShortage;
import com.jaeychoi.omnime.domain.roster.solve.SolveConflict;
import com.jaeychoi.omnime.domain.roster.solve.SolveKind;
import com.jaeychoi.omnime.domain.roster.solve.SolveOptions;
import com.jaeychoi.omnime.domain.roster.solve.SolveOutcome;
import com.jaeychoi.omnime.domain.roster.solve.SolveRelax;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * 계산과 대안 저장소. 상태를 바꾸는 쓰기는 모두 조건부 {@code UPDATE … WHERE status = …}다 — 워커가 여러 대여도 하나만 이긴다. 근무표 행 잠금
 * 안에서 부르면 그 트랜잭션에 들고, 밖에서 부르면 문장 하나가 한 트랜잭션이다.
 *
 * <p>대안 칸·되돌리기 사진·부족 칸은 표다({@code roster_candidate_cells}·{@code roster_draft_undo_cells}·{@code roster_solve_shortages}, 재설계
 * 5-3) — 근무·포지션은 UUID로 잇고 도메인에는 근무 규칙 안의 열쇠로 낸다. 배열 차례는 {@code sort_order}가 지킨다. 남은 jsonb 덩어리(부딪힌
 * 조건·숫자)의 모양은 이 파일의 문서 record가 정한다 — 도메인 이름을 바꿔도 저장된 덩어리가 깨지지 않게.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRosterSolveRuns implements RosterSolveRuns {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void insert(RosterSolveRun run) {
        jdbc.update(
                """
                INSERT INTO roster_solve_runs
                    (id, roster_id, kind, status, outcome, triggered_by, requested_by, keep_manual, allow_short_cells,
                     relax_type, relax_value, seed_offset, time_limit_seconds, input_hash, draft_version, conflict,
                     feasible, elapsed_ms, failure, attempts, lease_until, created_at, queued_at, started_at,
                     finished_at)
                VALUES (:id, :roster, :kind, :status, :outcome, :trigger, :by, :keepManual, :allowShort,
                        :relaxType, :relaxValue, :seed, :limit, :inputHash, :draftVersion, CAST(:conflict AS jsonb),
                        :feasible, :elapsed, :failure, :attempts, :lease, :created, :queued,
                        :started, :finished)
                """,
                new MapSqlParameterSource("id", run.id())
                        .addValue("roster", run.rosterId())
                        .addValue("kind", run.kind().name())
                        .addValue("status", run.status().name())
                        .addValue(
                                "outcome",
                                run.outcome() == null ? null : run.outcome().name())
                        .addValue("trigger", run.trigger().name())
                        .addValue("by", run.requestedBy())
                        .addValue("keepManual", run.options().keepManual())
                        .addValue("allowShort", run.options().allowShortCells())
                        .addValue(
                                "relaxType",
                                run.options().relax() == null
                                        ? null
                                        : run.options().relax().conditionType().name())
                        .addValue(
                                "relaxValue",
                                run.options().relax() == null
                                        ? null
                                        : run.options().relax().value())
                        .addValue("seed", run.options().seedOffset())
                        .addValue("limit", run.options().timeLimitSeconds())
                        .addValue("inputHash", run.inputHash())
                        .addValue("draftVersion", run.draftVersion())
                        .addValue("conflict", conflictJson(run.conflict()))
                        .addValue("feasible", run.feasible())
                        .addValue("elapsed", run.elapsedMs())
                        .addValue("failure", run.failure())
                        .addValue("attempts", run.attempts())
                        .addValue("lease", at(run.leaseUntil()))
                        .addValue("created", at(run.createdAt()))
                        .addValue("queued", at(run.queuedAt()))
                        .addValue("started", at(run.startedAt()))
                        .addValue("finished", at(run.finishedAt())));
        insertShortages(run.id(), run.shortages(), RosterRuleIds.of(jdbc, run.rosterId()));
    }

    @Override
    public Optional<RosterSolveRun> find(UUID runId) {
        return jdbc
                .query(
                        "SELECT * FROM roster_solve_runs WHERE id = :id",
                        new MapSqlParameterSource("id", runId),
                        (rs, i) -> run(rs))
                .stream()
                .findFirst()
                .map(this::withShortages);
    }

    @Override
    public Optional<RosterSolveRun> latest(UUID rosterId, java.util.Set<SolveKind> kinds) {
        if (kinds.isEmpty()) {
            return Optional.empty();
        }
        return jdbc
                .query(
                        """
                        SELECT * FROM roster_solve_runs WHERE roster_id = :roster AND kind IN (:kinds)
                         ORDER BY created_at DESC, id DESC LIMIT 1
                        """,
                        new MapSqlParameterSource("roster", rosterId)
                                .addValue(
                                        "kinds", kinds.stream().map(Enum::name).toList()),
                        (rs, i) -> run(rs))
                .stream()
                .findFirst()
                .map(this::withShortages);
    }

    @Override
    public List<RosterSolveRun> active(UUID rosterId) {
        return jdbc
                .query(
                        "SELECT * FROM roster_solve_runs WHERE roster_id = :roster AND status IN ('QUEUED', 'RUNNING')",
                        new MapSqlParameterSource("roster", rosterId),
                        (rs, i) -> run(rs))
                .stream()
                .map(this::withShortages)
                .toList();
    }

    @Override
    public boolean any(UUID rosterId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM roster_solve_runs WHERE roster_id = :roster)",
                new MapSqlParameterSource("roster", rosterId),
                Boolean.class));
    }

    @Override
    public int cancelActive(UUID rosterId, Instant now) {
        return jdbc.update(
                """
                UPDATE roster_solve_runs SET status = 'CANCELLED', lease_until = NULL, finished_at = :now
                 WHERE roster_id = :roster AND status IN ('QUEUED', 'RUNNING')
                """,
                new MapSqlParameterSource("roster", rosterId).addValue("now", at(now)));
    }

    @Override
    public Optional<RosterSolveRun> claim(UUID runId, Instant leaseUntil, Instant now) {
        return jdbc
                .query(
                        """
                        UPDATE roster_solve_runs
                           SET status = 'RUNNING', lease_until = :lease, started_at = :now, attempts = attempts + 1
                         WHERE id = :id AND status = 'QUEUED'
                        RETURNING *
                        """,
                        new MapSqlParameterSource("id", runId)
                                .addValue("lease", at(leaseUntil))
                                .addValue("now", at(now)),
                        (rs, i) -> run(rs))
                .stream()
                .findFirst()
                .map(this::withShortages);
    }

    @Override
    public boolean extendLease(UUID runId, Instant leaseUntil) {
        return jdbc.update(
                        "UPDATE roster_solve_runs SET lease_until = :lease WHERE id = :id AND status = 'RUNNING'",
                        new MapSqlParameterSource("id", runId).addValue("lease", at(leaseUntil)))
                == 1;
    }

    @Override
    public boolean finish(RosterSolveRun done) {
        boolean finished = jdbc.update(
                        """
                        UPDATE roster_solve_runs
                           SET status = :status, outcome = :outcome, input_hash = :inputHash,
                               conflict = CAST(:conflict AS jsonb),
                               feasible = :feasible, elapsed_ms = :elapsed, lease_until = NULL, finished_at = :finished
                         WHERE id = :id AND status = 'RUNNING'
                        """,
                        new MapSqlParameterSource("id", done.id())
                                .addValue("status", done.status().name())
                                .addValue(
                                        "outcome",
                                        done.outcome() == null
                                                ? null
                                                : done.outcome().name())
                                .addValue("inputHash", done.inputHash())
                                .addValue("conflict", conflictJson(done.conflict()))
                                .addValue("feasible", done.feasible())
                                .addValue("elapsed", done.elapsedMs())
                                .addValue("finished", at(done.finishedAt())))
                == 1;
        if (finished) {
            jdbc.update(
                    "DELETE FROM roster_solve_shortages WHERE run_id = :run",
                    new MapSqlParameterSource("run", done.id()));
            insertShortages(done.id(), done.shortages(), RosterRuleIds.of(jdbc, done.rosterId()));
        }
        return finished;
    }

    @Override
    public boolean fail(UUID runId, String failure, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_solve_runs SET status = 'FAILED', failure = :failure, lease_until = NULL,
                               finished_at = :now
                         WHERE id = :id AND status IN ('QUEUED', 'RUNNING')
                        """,
                        new MapSqlParameterSource("id", runId)
                                .addValue("failure", failure)
                                .addValue("now", at(now)))
                == 1;
    }

    @Override
    public boolean cancel(UUID runId, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_solve_runs SET status = 'CANCELLED', lease_until = NULL, finished_at = :now
                         WHERE id = :id AND status = 'RUNNING'
                        """,
                        new MapSqlParameterSource("id", runId).addValue("now", at(now)))
                == 1;
    }

    @Override
    public Optional<RosterSolveRun> reusable(
            UUID rosterId, SolveKind kind, String inputHash, int seedOffset, UUID except) {
        return jdbc
                .query(
                        """
                        SELECT * FROM roster_solve_runs
                         WHERE roster_id = :roster AND kind = :kind AND status = 'DONE' AND input_hash = :hash
                           AND seed_offset = :seed AND id <> :except
                         ORDER BY created_at DESC LIMIT 1
                        """,
                        new MapSqlParameterSource("roster", rosterId)
                                .addValue("kind", kind.name())
                                .addValue("hash", inputHash)
                                .addValue("seed", seedOffset)
                                .addValue("except", except),
                        (rs, i) -> run(rs))
                .stream()
                .findFirst()
                .map(this::withShortages);
    }

    @Override
    public void insertCandidates(List<RosterCandidate> candidates) {
        Function<UUID, RosterRuleIds> keys = keys();
        MapSqlParameterSource[] rows = candidates.stream()
                .map(candidate -> new MapSqlParameterSource("id", candidate.id())
                        .addValue("run", candidate.runId())
                        .addValue("rank", candidate.rank())
                        .addValue(
                                "character",
                                candidate.character() == null
                                        ? null
                                        : candidate.character().name())
                        .addValue("scores", write(ScoresDocument.of(candidate.scores())))
                        .addValue("created", at(candidate.createdAt())))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(
                """
                INSERT INTO roster_candidates (id, run_id, rank, candidate_character, scores, created_at)
                VALUES (:id, :run, :rank, :character, CAST(:scores AS jsonb), :created)
                """,
                rows);
        List<MapSqlParameterSource> cells = new ArrayList<>();
        for (RosterCandidate candidate : candidates) {
            RosterRuleIds ids = keys.apply(candidate.rosterId());
            List<CandidateCell> own = candidate.cells();
            for (int order = 0; order < own.size(); order++) {
                CandidateCell cell = own.get(order);
                cells.add(new MapSqlParameterSource("candidate", candidate.id())
                        .addValue("order", order)
                        .addValue("member", cell.memberId())
                        .addValue("date", cell.date())
                        .addValue("shift", ids.shift(cell.shiftId()))
                        .addValue("position", ids.position(cell.positionId())));
            }
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_candidate_cells (candidate_id, sort_order, member_id, work_date, shift_type_id, position_id)
                VALUES (:candidate, :order, :member, :date, :shift, :position)
                """,
                cells.toArray(MapSqlParameterSource[]::new));
    }

    @Override
    public List<RosterCandidate> candidates(UUID runId) {
        return candidatesWhere("d.run_id = :key ORDER BY d.rank", runId);
    }

    @Override
    public Optional<RosterCandidate> candidate(UUID candidateId) {
        return candidatesWhere("d.id = :key", candidateId).stream().findFirst();
    }

    /** 대안 줄(근무표는 계산을 거쳐)과 칸·되돌리기 사진을 함께 읽는다. */
    private List<RosterCandidate> candidatesWhere(String condition, UUID key) {
        List<CandidateRow> rows = jdbc.query(
                "SELECT d.*, s.roster_id FROM roster_candidates d JOIN roster_solve_runs s ON s.id = d.run_id WHERE "
                        + condition,
                new MapSqlParameterSource("key", key),
                (rs, i) -> CandidateRow.of(rs));
        if (rows.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource ids = new MapSqlParameterSource(
                "ids", rows.stream().map(CandidateRow::id).toList());
        Map<UUID, List<CandidateCell>> cells = new HashMap<>();
        jdbc.query(
                "SELECT c.candidate_id, c.member_id, c.work_date, " + RosterRows.CELL_KEYS
                        + " FROM roster_candidate_cells c" + RosterRows.cellKeysJoin("c")
                        + " WHERE c.candidate_id IN (:ids) ORDER BY c.candidate_id, c.sort_order",
                ids,
                rs -> {
                    cells.computeIfAbsent(rs.getObject("candidate_id", UUID.class), any -> new ArrayList<>())
                            .add(new CandidateCell(
                                    rs.getObject("member_id", UUID.class),
                                    rs.getObject("work_date", LocalDate.class),
                                    rs.getString("shift_key"),
                                    rs.getString("position_key")));
                });
        Map<UUID, List<RosterAssignment>> previous = new HashMap<>();
        jdbc.query(
                "SELECT c.*, " + RosterRows.CELL_KEYS + " FROM roster_draft_undo_cells c" + RosterRows.cellKeysJoin("c")
                        + " WHERE c.candidate_id IN (:ids) ORDER BY c.candidate_id, c.sort_order",
                ids,
                rs -> {
                    previous.computeIfAbsent(rs.getObject("candidate_id", UUID.class), any -> new ArrayList<>())
                            .add(RosterRows.assignment(rs));
                });
        return rows.stream()
                .map(row -> row.toCandidate(
                        cells.getOrDefault(row.id(), List.of()),
                        // 적용한 대안만 사진이 있다 — 빈 다듬기에 적용했으면 빈 사진이다.
                        row.appliedAt() == null ? null : previous.getOrDefault(row.id(), List.of())))
                .toList();
    }

    @Override
    public void markChosen(UUID candidateId, Instant now) {
        jdbc.update(
                "UPDATE roster_candidates SET chosen_at = :now WHERE id = :id",
                new MapSqlParameterSource("id", candidateId).addValue("now", at(now)));
    }

    @Override
    public void markApplied(UUID candidateId, List<RosterAssignment> previous, int appliedVersion, Instant now) {
        RosterRuleIds ids = jdbc
                .queryForList(
                        "SELECT s.roster_id FROM roster_candidates d JOIN roster_solve_runs s ON s.id = d.run_id"
                                + " WHERE d.id = :id",
                        new MapSqlParameterSource("id", candidateId),
                        UUID.class)
                .stream()
                .findFirst()
                .map(rosterId -> RosterRuleIds.of(jdbc, rosterId))
                .orElse(null);
        if (ids == null) {
            return;
        }
        jdbc.update(
                """
                UPDATE roster_candidates SET applied_at = :now, chosen_at = :now, applied_version = :version
                 WHERE id = :id
                """,
                new MapSqlParameterSource("id", candidateId)
                        .addValue("now", at(now))
                        .addValue("version", appliedVersion));
        jdbc.update(
                "DELETE FROM roster_draft_undo_cells WHERE candidate_id = :id",
                new MapSqlParameterSource("id", candidateId));
        MapSqlParameterSource[] rows = new MapSqlParameterSource[previous.size()];
        for (int order = 0; order < previous.size(); order++) {
            RosterAssignment cell = previous.get(order);
            rows[order] = new MapSqlParameterSource("candidate", candidateId)
                    .addValue("order", order)
                    .addValue("member", cell.memberId())
                    .addValue("date", cell.date())
                    .addValue("shift", ids.shift(cell.shiftId()))
                    .addValue("position", ids.position(cell.positionId()))
                    .addValue("origin", cell.origin().name())
                    .addValue("waived", cell.waived())
                    .addValue("forced", cell.forced());
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_draft_undo_cells
                    (candidate_id, sort_order, member_id, work_date, shift_type_id, position_id, origin, waived, forced)
                VALUES (:candidate, :order, :member, :date, :shift, :position, :origin, :waived, :forced)
                """,
                rows);
    }

    @Override
    public boolean markUndone(UUID candidateId, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_candidates SET undone_at = :now
                         WHERE id = :id AND applied_at IS NOT NULL AND undone_at IS NULL
                        """,
                        new MapSqlParameterSource("id", candidateId).addValue("now", at(now)))
                == 1;
    }

    @Override
    public List<UUID> staleQueued(Instant queuedBefore, int limit) {
        return jdbc.queryForList(
                """
                SELECT id FROM roster_solve_runs WHERE status = 'QUEUED' AND queued_at < :before
                 ORDER BY queued_at LIMIT :limit
                """,
                new MapSqlParameterSource("before", at(queuedBefore)).addValue("limit", limit),
                UUID.class);
    }

    @Override
    public boolean touchQueued(UUID runId, Instant now) {
        return jdbc.update(
                        "UPDATE roster_solve_runs SET queued_at = :now WHERE id = :id AND status = 'QUEUED'",
                        new MapSqlParameterSource("id", runId).addValue("now", at(now)))
                == 1;
    }

    @Override
    public List<RosterSolveRun> expiredRunning(Instant now, int limit) {
        return jdbc
                .query(
                        """
                        SELECT * FROM roster_solve_runs WHERE status = 'RUNNING' AND lease_until < :now
                         ORDER BY lease_until LIMIT :limit
                        """,
                        new MapSqlParameterSource("now", at(now)).addValue("limit", limit),
                        (rs, i) -> run(rs))
                .stream()
                .map(this::withShortages)
                .toList();
    }

    @Override
    public boolean requeue(UUID runId, Instant now) {
        return jdbc.update(
                        """
                        UPDATE roster_solve_runs SET status = 'QUEUED', lease_until = NULL, queued_at = :now
                         WHERE id = :id AND status = 'RUNNING' AND lease_until < :now
                        """,
                        new MapSqlParameterSource("id", runId).addValue("now", at(now)))
                == 1;
    }

    // ---- 행 ----

    /** 한 번 부르는 동안 근무표마다 열쇠 대응을 한 번만 읽는다. 도메인에는 열쇠로 낸다. */
    private Function<UUID, RosterRuleIds> keys() {
        Map<UUID, RosterRuleIds> cache = new HashMap<>();
        return rosterId -> cache.computeIfAbsent(rosterId, id -> RosterRuleIds.of(jdbc, id));
    }

    /** 부족 칸을 차례대로 넣는다 — 칸마다 그날 "안 돼요"를 낸 사람도 차례대로. */
    private void insertShortages(UUID runId, List<SlotShortage> shortages, RosterRuleIds ids) {
        if (shortages == null || shortages.isEmpty()) {
            return;
        }
        List<MapSqlParameterSource> slots = new ArrayList<>();
        List<MapSqlParameterSource> people = new ArrayList<>();
        for (int order = 0; order < shortages.size(); order++) {
            SlotShortage shortage = shortages.get(order);
            slots.add(new MapSqlParameterSource("run", runId)
                    .addValue("order", order)
                    .addValue("date", shortage.date())
                    .addValue("shift", ids.shift(shortage.shiftId()))
                    .addValue("position", ids.position(shortage.positionId()))
                    .addValue("needed", shortage.needed())
                    .addValue("available", shortage.available()));
            List<UUID> unavailable = shortage.unavailableMemberIds();
            for (int person = 0; person < unavailable.size(); person++) {
                people.add(new MapSqlParameterSource("run", runId)
                        .addValue("shortage", order)
                        .addValue("order", person)
                        .addValue("member", unavailable.get(person)));
            }
        }
        jdbc.batchUpdate(
                """
                INSERT INTO roster_solve_shortages (run_id, sort_order, work_date, shift_type_id, position_id, needed, available)
                VALUES (:run, :order, :date, :shift, :position, :needed, :available)
                """,
                slots.toArray(MapSqlParameterSource[]::new));
        jdbc.batchUpdate(
                """
                INSERT INTO roster_solve_shortage_users (run_id, shortage_order, sort_order, member_id)
                VALUES (:run, :shortage, :order, :member)
                """,
                people.toArray(MapSqlParameterSource[]::new));
    }

    /** 계산에 부족 칸을 붙인다. 부족 칸이 없는 계산이 대부분이라 한 번 세어 보고 읽는다. */
    private RosterSolveRun withShortages(RosterSolveRun run) {
        MapSqlParameterSource byRun = new MapSqlParameterSource("run", run.id());
        Map<Integer, List<UUID>> people = new HashMap<>();
        jdbc.query(
                "SELECT shortage_order, member_id FROM roster_solve_shortage_users WHERE run_id = :run"
                        + " ORDER BY shortage_order, sort_order",
                byRun,
                rs -> {
                    people.computeIfAbsent(rs.getInt("shortage_order"), any -> new ArrayList<>())
                            .add(rs.getObject("member_id", UUID.class));
                });
        List<SlotShortage> shortages = jdbc.query(
                "SELECT c.sort_order, c.work_date, c.needed, c.available, " + RosterRows.CELL_KEYS
                        + " FROM roster_solve_shortages c" + RosterRows.cellKeysJoin("c")
                        + " WHERE c.run_id = :run ORDER BY c.sort_order",
                byRun,
                (rs, i) -> new SlotShortage(
                        rs.getObject("work_date", LocalDate.class),
                        rs.getString("shift_key"),
                        rs.getString("position_key"),
                        rs.getInt("needed"),
                        rs.getInt("available"),
                        people.getOrDefault(rs.getInt("sort_order"), List.of())));
        return shortages.isEmpty() ? run : run.withShortages(shortages);
    }

    /** 부족 칸을 붙이기 전의 계산. */
    private static RosterSolveRun run(ResultSet rs) throws SQLException {
        String relaxType = rs.getString("relax_type");
        SolveRelax relax = relaxType == null
                ? null
                : new SolveRelax(ConditionType.valueOf(relaxType), rs.getObject("relax_value", Integer.class));
        String outcome = rs.getString("outcome");
        return new RosterSolveRun(
                rs.getObject("id", UUID.class),
                rs.getObject("roster_id", UUID.class),
                SolveKind.valueOf(rs.getString("kind")),
                RunStatus.valueOf(rs.getString("status")),
                outcome == null ? null : SolveOutcome.valueOf(outcome),
                new SolveOptions(
                        rs.getBoolean("keep_manual"),
                        rs.getBoolean("allow_short_cells"),
                        relax,
                        rs.getInt("seed_offset"),
                        rs.getInt("time_limit_seconds")),
                RunTrigger.valueOf(rs.getString("triggered_by")),
                rs.getObject("requested_by", UUID.class),
                rs.getString("input_hash"),
                rs.getObject("draft_version", Integer.class),
                conflictOf(rs.getString("conflict")),
                List.of(),
                rs.getObject("feasible", Boolean.class),
                rs.getObject("elapsed_ms", Long.class),
                rs.getString("failure"),
                rs.getInt("attempts"),
                RosterRows.instant(rs, "lease_until"),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "queued_at"),
                RosterRows.instant(rs, "started_at"),
                RosterRows.instant(rs, "finished_at"));
    }

    /** 칸·사진을 붙이기 전의 대안 줄. 근무표는 계산의 것이다. */
    private record CandidateRow(
            UUID id,
            UUID runId,
            UUID rosterId,
            int rank,
            CandidateCharacter character,
            CandidateScores scores,
            Instant createdAt,
            Instant chosenAt,
            Instant appliedAt,
            Integer appliedVersion,
            Instant undoneAt) {

        static CandidateRow of(ResultSet rs) throws SQLException {
            String character = rs.getString("candidate_character");
            return new CandidateRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("run_id", UUID.class),
                    rs.getObject("roster_id", UUID.class),
                    rs.getInt("rank"),
                    character == null ? null : CandidateCharacter.valueOf(character),
                    read(rs.getString("scores"), new TypeReference<ScoresDocument>() {})
                            .toScores(),
                    RosterRows.instant(rs, "created_at"),
                    RosterRows.instant(rs, "chosen_at"),
                    RosterRows.instant(rs, "applied_at"),
                    rs.getObject("applied_version", Integer.class),
                    RosterRows.instant(rs, "undone_at"));
        }

        RosterCandidate toCandidate(List<CandidateCell> cells, List<RosterAssignment> previous) {
            return new RosterCandidate(
                    id,
                    runId,
                    rosterId,
                    rank,
                    character,
                    scores,
                    cells,
                    createdAt,
                    chosenAt,
                    appliedAt,
                    previous,
                    appliedVersion,
                    undoneAt);
        }
    }

    // ---- jsonb ----

    private static String conflictJson(SolveConflict conflict) {
        return conflict == null
                ? null
                : write(new ConflictDocument(
                        conflict.conditions().stream()
                                .map(c -> new ConditionDocument(
                                        c.type(), c.value(), c.label(), c.relaxable(), c.suggestedValue()))
                                .toList(),
                        conflict.summary()));
    }

    private static SolveConflict conflictOf(String json) {
        if (json == null) {
            return null;
        }
        ConflictDocument document = read(json, new TypeReference<ConflictDocument>() {});
        return new SolveConflict(
                document.conditions().stream()
                        .map(c -> new ConflictCondition(
                                c.type(), c.value(), c.label(), c.relaxable(), c.suggestedValue()))
                        .toList(),
                document.summary());
    }

    private static String write(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("roster solve document is not writable", e);
        }
    }

    private static <T> T read(String json, TypeReference<T> type) {
        try {
            return JSON.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("roster solve document is not readable", e);
        }
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    record ScoresDocument(
            int requestsMetPercent, int countSpread, int weekendSpread, int maxConsecutive, int violations) {

        static ScoresDocument of(CandidateScores scores) {
            return new ScoresDocument(
                    scores.requestsMetPercent(),
                    scores.countSpread(),
                    scores.weekendSpread(),
                    scores.maxConsecutive(),
                    scores.violations());
        }

        CandidateScores toScores() {
            return new CandidateScores(requestsMetPercent, countSpread, weekendSpread, maxConsecutive, violations);
        }
    }

    record ConditionDocument(String type, Integer value, String label, boolean relaxable, Integer suggestedValue) {}

    record ConflictDocument(List<ConditionDocument> conditions, String summary) {}
}
