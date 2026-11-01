package com.jaeychoi.omnime.infrastructure.persistence.roster;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
import com.jaeychoi.omnime.domain.roster.AssignmentOrigin;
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
 * <p>jsonb 덩어리(칸·부딪힌 조건·부족 칸·숫자)의 모양은 이 파일의 문서 record가 정한다 — 도메인 이름을 바꿔도 저장된 덩어리가 깨지지 않게.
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
                     relax_type, relax_value, seed_offset, time_limit_seconds, input_hash, draft_hash, conflict,
                     shortages, feasible, elapsed_ms, failure, attempts, lease_until, created_at, queued_at, started_at,
                     finished_at)
                VALUES (:id, :roster, :kind, :status, :outcome, :trigger, :by, :keepManual, :allowShort,
                        :relaxType, :relaxValue, :seed, :limit, :inputHash, :draftHash, CAST(:conflict AS jsonb),
                        CAST(:shortages AS jsonb), :feasible, :elapsed, :failure, :attempts, :lease, :created, :queued,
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
                        .addValue("draftHash", run.draftHash())
                        .addValue("conflict", conflictJson(run.conflict()))
                        .addValue("shortages", shortagesJson(run.shortages(), keys().apply(run.rosterId())))
                        .addValue("feasible", run.feasible())
                        .addValue("elapsed", run.elapsedMs())
                        .addValue("failure", run.failure())
                        .addValue("attempts", run.attempts())
                        .addValue("lease", at(run.leaseUntil()))
                        .addValue("created", at(run.createdAt()))
                        .addValue("queued", at(run.queuedAt()))
                        .addValue("started", at(run.startedAt()))
                        .addValue("finished", at(run.finishedAt())));
    }

    @Override
    public Optional<RosterSolveRun> find(UUID runId) {
        return jdbc
                .query(
                        "SELECT * FROM roster_solve_runs WHERE id = :id",
                        new MapSqlParameterSource("id", runId),
                        (rs, i) -> run(rs, keys()))
                .stream()
                .findFirst();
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
                        (rs, i) -> run(rs, keys()))
                .stream()
                .findFirst();
    }

    @Override
    public List<RosterSolveRun> active(UUID rosterId) {
        return jdbc.query(
                "SELECT * FROM roster_solve_runs WHERE roster_id = :roster AND status IN ('QUEUED', 'RUNNING')",
                new MapSqlParameterSource("roster", rosterId),
                (rs, i) -> run(rs, keys()));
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
                        (rs, i) -> run(rs, keys()))
                .stream()
                .findFirst();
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
        return jdbc.update(
                        """
                        UPDATE roster_solve_runs
                           SET status = :status, outcome = :outcome, input_hash = :inputHash,
                               conflict = CAST(:conflict AS jsonb), shortages = CAST(:shortages AS jsonb),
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
                                .addValue("shortages", shortagesJson(done.shortages(), keys().apply(done.rosterId())))
                                .addValue("feasible", done.feasible())
                                .addValue("elapsed", done.elapsedMs())
                                .addValue("finished", at(done.finishedAt())))
                == 1;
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
                        (rs, i) -> run(rs, keys()))
                .stream()
                .findFirst();
    }

    @Override
    public void insertCandidates(List<RosterCandidate> candidates) {
        Function<UUID, RosterRuleIds> keys = keys();
        MapSqlParameterSource[] rows = candidates.stream()
                .map(candidate -> new MapSqlParameterSource("id", candidate.id())
                        .addValue("run", candidate.runId())
                        .addValue("roster", candidate.rosterId())
                        .addValue("rank", candidate.rank())
                        .addValue(
                                "character",
                                candidate.character() == null
                                        ? null
                                        : candidate.character().name())
                        .addValue("scores", write(ScoresDocument.of(candidate.scores())))
                        .addValue("cells", cellsJson(candidate.cells(), keys.apply(candidate.rosterId())))
                        .addValue("created", at(candidate.createdAt())))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate(
                """
                INSERT INTO roster_candidates
                    (id, run_id, roster_id, rank, candidate_character, scores, assignments, created_at)
                VALUES (:id, :run, :roster, :rank, :character, CAST(:scores AS jsonb), CAST(:cells AS jsonb), :created)
                """,
                rows);
    }

    @Override
    public List<RosterCandidate> candidates(UUID runId) {
        Function<UUID, RosterRuleIds> keys = keys();
        return jdbc.query(
                "SELECT * FROM roster_candidates WHERE run_id = :run ORDER BY rank",
                new MapSqlParameterSource("run", runId),
                (rs, i) -> candidate(rs, keys));
    }

    @Override
    public Optional<RosterCandidate> candidate(UUID candidateId) {
        return jdbc
                .query(
                        "SELECT * FROM roster_candidates WHERE id = :id",
                        new MapSqlParameterSource("id", candidateId),
                        (rs, i) -> candidate(rs, keys()))
                .stream()
                .findFirst();
    }

    @Override
    public void markChosen(UUID candidateId, Instant now) {
        jdbc.update(
                "UPDATE roster_candidates SET chosen_at = :now WHERE id = :id",
                new MapSqlParameterSource("id", candidateId).addValue("now", at(now)));
    }

    @Override
    public void markApplied(UUID candidateId, List<RosterAssignment> previous, String appliedHash, Instant now) {
        RosterRuleIds ids = jdbc
                .queryForList(
                        "SELECT roster_id FROM roster_candidates WHERE id = :id",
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
                UPDATE roster_candidates
                   SET applied_at = :now, chosen_at = :now, previous_assignments = CAST(:previous AS jsonb),
                       applied_hash = :hash
                 WHERE id = :id
                """,
                new MapSqlParameterSource("id", candidateId)
                        .addValue("now", at(now))
                        .addValue(
                                "previous",
                                write(previous.stream()
                                        .map(cell -> AssignmentDocument.of(cell, ids))
                                        .toList()))
                        .addValue("hash", appliedHash));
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
        return jdbc.query(
                """
                SELECT * FROM roster_solve_runs WHERE status = 'RUNNING' AND lease_until < :now
                 ORDER BY lease_until LIMIT :limit
                """,
                new MapSqlParameterSource("now", at(now)).addValue("limit", limit),
                (rs, i) -> run(rs, keys()));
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

    /** 한 번 부르는 동안 근무표마다 열쇠 대응을 한 번만 읽는다. JSON 안의 칸은 UUID로 담고 도메인에는 열쇠로 낸다. */
    private Function<UUID, RosterRuleIds> keys() {
        Map<UUID, RosterRuleIds> cache = new HashMap<>();
        return rosterId -> cache.computeIfAbsent(rosterId, id -> RosterRuleIds.of(jdbc, id));
    }

    private static RosterSolveRun run(ResultSet rs, Function<UUID, RosterRuleIds> keys) throws SQLException {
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
                rs.getString("draft_hash"),
                conflictOf(rs.getString("conflict")),
                shortagesOf(rs.getString("shortages"), keys, rs.getObject("roster_id", UUID.class)),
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

    private static RosterCandidate candidate(ResultSet rs, Function<UUID, RosterRuleIds> keys) throws SQLException {
        String character = rs.getString("candidate_character");
        UUID rosterId = rs.getObject("roster_id", UUID.class);
        String previous = rs.getString("previous_assignments");
        return new RosterCandidate(
                rs.getObject("id", UUID.class),
                rs.getObject("run_id", UUID.class),
                rs.getObject("roster_id", UUID.class),
                rs.getInt("rank"),
                character == null ? null : CandidateCharacter.valueOf(character),
                read(rs.getString("scores"), new TypeReference<ScoresDocument>() {})
                        .toScores(),
                read(rs.getString("assignments"), new TypeReference<List<CellDocument>>() {}).stream()
                        .map(cell -> cell.toCell(keys.apply(rosterId)))
                        .toList(),
                RosterRows.instant(rs, "created_at"),
                RosterRows.instant(rs, "chosen_at"),
                RosterRows.instant(rs, "applied_at"),
                previous == null
                        ? null
                        : read(previous, new TypeReference<List<AssignmentDocument>>() {}).stream()
                                .map(cell -> cell.toAssignment(keys.apply(rosterId)))
                                .toList(),
                rs.getString("applied_hash"),
                RosterRows.instant(rs, "undone_at"));
    }

    // ---- jsonb ----

    private static String cellsJson(List<CandidateCell> cells, RosterRuleIds ids) {
        return write(cells.stream().map(cell -> CellDocument.of(cell, ids)).toList());
    }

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

    private static String shortagesJson(List<SlotShortage> shortages, RosterRuleIds ids) {
        return shortages == null || shortages.isEmpty()
                ? null
                : write(shortages.stream()
                        .map(shortage -> ShortageDocument.of(shortage, ids))
                        .toList());
    }

    private static List<SlotShortage> shortagesOf(String json, Function<UUID, RosterRuleIds> keys, UUID rosterId) {
        return json == null
                ? List.of()
                : read(json, new TypeReference<List<ShortageDocument>>() {}).stream()
                        .map(shortage -> shortage.toShortage(keys.apply(rosterId)))
                        .toList();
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

    record CellDocument(String userId, String date, String shiftId, String positionId) {

        static CellDocument of(CandidateCell cell, RosterRuleIds ids) {
            return new CellDocument(
                    cell.userId().toString(),
                    cell.date().toString(),
                    ids.shiftRef(cell.shiftId()),
                    ids.positionRef(cell.positionId()));
        }

        CandidateCell toCell(RosterRuleIds ids) {
            return new CandidateCell(
                    UUID.fromString(userId), LocalDate.parse(date), ids.shiftKey(shiftId), ids.positionKey(positionId));
        }
    }

    record AssignmentDocument(
            String userId,
            String date,
            String shiftId,
            String positionId,
            String origin,
            boolean waived,
            boolean forced) {

        static AssignmentDocument of(RosterAssignment cell, RosterRuleIds ids) {
            return new AssignmentDocument(
                    cell.userId().toString(),
                    cell.date().toString(),
                    ids.shiftRef(cell.shiftId()),
                    ids.positionRef(cell.positionId()),
                    cell.origin().name(),
                    cell.waived(),
                    cell.forced());
        }

        RosterAssignment toAssignment(RosterRuleIds ids) {
            return new RosterAssignment(
                    UUID.fromString(userId),
                    LocalDate.parse(date),
                    ids.shiftKey(shiftId),
                    ids.positionKey(positionId),
                    AssignmentOrigin.valueOf(origin),
                    waived,
                    forced);
        }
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

    record ShortageDocument(
            String date,
            String shiftId,
            String positionId,
            int needed,
            int available,
            List<String> unavailableUserIds) {

        static ShortageDocument of(SlotShortage shortage, RosterRuleIds ids) {
            return new ShortageDocument(
                    shortage.date().toString(),
                    ids.shiftRef(shortage.shiftId()),
                    ids.positionRef(shortage.positionId()),
                    shortage.needed(),
                    shortage.available(),
                    shortage.unavailableUserIds().stream().map(UUID::toString).toList());
        }

        SlotShortage toShortage(RosterRuleIds ids) {
            return new SlotShortage(
                    LocalDate.parse(date),
                    ids.shiftKey(shiftId),
                    ids.positionKey(positionId),
                    needed,
                    available,
                    unavailableUserIds.stream().map(UUID::fromString).toList());
        }
    }
}
