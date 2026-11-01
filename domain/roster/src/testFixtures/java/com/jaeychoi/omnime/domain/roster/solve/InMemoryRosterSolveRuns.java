package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/** 계산 저장소의 인메모리 대역. 조건부 쓰기의 뜻은 JDBC 어댑터와 같다. */
public class InMemoryRosterSolveRuns implements RosterSolveRuns {

    private final Map<UUID, RosterSolveRun> runs = new LinkedHashMap<>();
    private final Map<UUID, RosterCandidate> candidates = new LinkedHashMap<>();

    @Override
    public synchronized void insert(RosterSolveRun run) {
        runs.put(run.id(), run);
    }

    @Override
    public synchronized Optional<RosterSolveRun> find(UUID runId) {
        return Optional.ofNullable(runs.get(runId));
    }

    @Override
    public synchronized Optional<RosterSolveRun> latest(UUID rosterId, java.util.Set<SolveKind> kinds) {
        return runs.values().stream()
                .filter(run -> run.rosterId().equals(rosterId) && kinds.contains(run.kind()))
                .max(Comparator.comparing(RosterSolveRun::createdAt).thenComparing(RosterSolveRun::id));
    }

    @Override
    public synchronized List<RosterSolveRun> active(UUID rosterId) {
        return runs.values().stream()
                .filter(run -> run.rosterId().equals(rosterId) && run.status().active())
                .toList();
    }

    @Override
    public synchronized boolean any(UUID rosterId) {
        return runs.values().stream().anyMatch(run -> run.rosterId().equals(rosterId));
    }

    @Override
    public synchronized int cancelActive(UUID rosterId, Instant now) {
        int cancelled = 0;
        for (RosterSolveRun run : List.copyOf(runs.values())) {
            if (run.rosterId().equals(rosterId) && run.status().active()) {
                runs.put(run.id(), with(run, RunStatus.CANCELLED, run.leaseUntil(), run.attempts(), null, now));
                cancelled++;
            }
        }
        return cancelled;
    }

    @Override
    public synchronized Optional<RosterSolveRun> claim(UUID runId, Instant leaseUntil, Instant now) {
        RosterSolveRun run = runs.get(runId);
        if (run == null || run.status() != RunStatus.QUEUED) {
            return Optional.empty();
        }
        RosterSolveRun claimed = new RosterSolveRun(
                run.id(),
                run.rosterId(),
                run.kind(),
                RunStatus.RUNNING,
                run.outcome(),
                run.options(),
                run.trigger(),
                run.requestedBy(),
                run.inputHash(),
                run.draftVersion(),
                run.conflict(),
                run.shortages(),
                run.feasible(),
                run.elapsedMs(),
                run.failure(),
                run.attempts() + 1,
                leaseUntil,
                run.createdAt(),
                run.queuedAt(),
                now,
                null);
        runs.put(runId, claimed);
        return Optional.of(claimed);
    }

    @Override
    public synchronized boolean extendLease(UUID runId, Instant leaseUntil) {
        RosterSolveRun run = runs.get(runId);
        if (run == null || run.status() != RunStatus.RUNNING) {
            return false;
        }
        runs.put(runId, with(run, RunStatus.RUNNING, leaseUntil, run.attempts(), null, null));
        return true;
    }

    @Override
    public synchronized boolean finish(RosterSolveRun done) {
        RosterSolveRun run = runs.get(done.id());
        if (run == null || run.status() != RunStatus.RUNNING) {
            return false;
        }
        runs.put(done.id(), done);
        return true;
    }

    @Override
    public synchronized boolean fail(UUID runId, String failure, Instant now) {
        RosterSolveRun run = runs.get(runId);
        if (run == null || !run.status().active()) {
            return false;
        }
        runs.put(runId, with(run, RunStatus.FAILED, null, run.attempts(), failure, now));
        return true;
    }

    @Override
    public synchronized boolean cancel(UUID runId, Instant now) {
        RosterSolveRun run = runs.get(runId);
        if (run == null || run.status() != RunStatus.RUNNING) {
            return false;
        }
        runs.put(runId, with(run, RunStatus.CANCELLED, null, run.attempts(), null, now));
        return true;
    }

    @Override
    public synchronized Optional<RosterSolveRun> reusable(
            UUID rosterId, SolveKind kind, String inputHash, int seedOffset, UUID except) {
        return runs.values().stream()
                .filter(run -> run.rosterId().equals(rosterId)
                        && run.kind() == kind
                        && run.status() == RunStatus.DONE
                        && inputHash.equals(run.inputHash())
                        && run.options().seedOffset() == seedOffset
                        && !run.id().equals(except))
                .reduce((first, second) -> second);
    }

    @Override
    public synchronized void insertCandidates(List<RosterCandidate> found) {
        found.forEach(candidate -> candidates.put(candidate.id(), candidate));
    }

    @Override
    public synchronized List<RosterCandidate> candidates(UUID runId) {
        return candidates.values().stream()
                .filter(candidate -> candidate.runId().equals(runId))
                .sorted(Comparator.comparingInt(RosterCandidate::rank))
                .toList();
    }

    @Override
    public synchronized Optional<RosterCandidate> candidate(UUID candidateId) {
        return Optional.ofNullable(candidates.get(candidateId));
    }

    @Override
    public synchronized void markChosen(UUID candidateId, Instant now) {
        RosterCandidate c = candidates.get(candidateId);
        candidates.put(
                candidateId,
                new RosterCandidate(
                        c.id(),
                        c.runId(),
                        c.rosterId(),
                        c.rank(),
                        c.character(),
                        c.scores(),
                        c.cells(),
                        c.createdAt(),
                        now,
                        c.appliedAt(),
                        c.previous(),
                        c.appliedVersion(),
                        c.undoneAt()));
    }

    @Override
    public synchronized void markApplied(
            UUID candidateId, List<RosterAssignment> previous, int appliedVersion, Instant now) {
        RosterCandidate c = candidates.get(candidateId);
        candidates.put(
                candidateId,
                new RosterCandidate(
                        c.id(),
                        c.runId(),
                        c.rosterId(),
                        c.rank(),
                        c.character(),
                        c.scores(),
                        c.cells(),
                        c.createdAt(),
                        c.chosenAt(),
                        now,
                        previous,
                        appliedVersion,
                        c.undoneAt()));
    }

    @Override
    public synchronized boolean markUndone(UUID candidateId, Instant now) {
        RosterCandidate c = candidates.get(candidateId);
        if (c == null || c.appliedAt() == null || c.undoneAt() != null) {
            return false;
        }
        candidates.put(
                candidateId,
                new RosterCandidate(
                        c.id(),
                        c.runId(),
                        c.rosterId(),
                        c.rank(),
                        c.character(),
                        c.scores(),
                        c.cells(),
                        c.createdAt(),
                        c.chosenAt(),
                        c.appliedAt(),
                        c.previous(),
                        c.appliedVersion(),
                        now));
        return true;
    }

    @Override
    public synchronized List<UUID> staleQueued(Instant queuedBefore, int limit) {
        return runs.values().stream()
                .filter(run ->
                        run.status() == RunStatus.QUEUED && run.queuedAt().isBefore(queuedBefore))
                .map(RosterSolveRun::id)
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized boolean touchQueued(UUID runId, Instant now) {
        RosterSolveRun run = runs.get(runId);
        if (run == null || run.status() != RunStatus.QUEUED) {
            return false;
        }
        runs.put(
                runId,
                new RosterSolveRun(
                        run.id(),
                        run.rosterId(),
                        run.kind(),
                        run.status(),
                        run.outcome(),
                        run.options(),
                        run.trigger(),
                        run.requestedBy(),
                        run.inputHash(),
                        run.draftVersion(),
                        run.conflict(),
                        run.shortages(),
                        run.feasible(),
                        run.elapsedMs(),
                        run.failure(),
                        run.attempts(),
                        run.leaseUntil(),
                        run.createdAt(),
                        now,
                        run.startedAt(),
                        run.finishedAt()));
        return true;
    }

    @Override
    public synchronized List<RosterSolveRun> expiredRunning(Instant now, int limit) {
        return runs.values().stream()
                .filter(run -> run.status() == RunStatus.RUNNING
                        && run.leaseUntil() != null
                        && run.leaseUntil().isBefore(now))
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized boolean requeue(UUID runId, Instant now) {
        RosterSolveRun run = runs.get(runId);
        if (run == null
                || run.status() != RunStatus.RUNNING
                || run.leaseUntil() == null
                || !run.leaseUntil().isBefore(now)) {
            return false;
        }
        runs.put(
                runId,
                new RosterSolveRun(
                        run.id(),
                        run.rosterId(),
                        run.kind(),
                        RunStatus.QUEUED,
                        run.outcome(),
                        run.options(),
                        run.trigger(),
                        run.requestedBy(),
                        run.inputHash(),
                        run.draftVersion(),
                        run.conflict(),
                        run.shortages(),
                        run.feasible(),
                        run.elapsedMs(),
                        run.failure(),
                        run.attempts(),
                        null,
                        run.createdAt(),
                        now,
                        run.startedAt(),
                        run.finishedAt()));
        return true;
    }

    /**
     * 게시가 하는 정리 — 고르지 않은 대안을 지우고, 대안을 잃은 계산의 지문을 비운다(JDBC 어댑터의 {@code LockedRoster#publish}와 같다).
     * {@code InMemoryRosters#onPublish}에 걸어 쓴다.
     */
    public synchronized void pruneUnchosen(UUID rosterId) {
        java.util.Set<UUID> pruned = new java.util.HashSet<>();
        candidates.values().removeIf(candidate -> {
            boolean drop = candidate.rosterId().equals(rosterId) && candidate.chosenAt() == null;
            if (drop) {
                pruned.add(candidate.runId());
            }
            return drop;
        });
        for (UUID runId : pruned) {
            RosterSolveRun run = runs.get(runId);
            runs.put(
                    runId,
                    new RosterSolveRun(
                            run.id(),
                            run.rosterId(),
                            run.kind(),
                            run.status(),
                            run.outcome(),
                            run.options(),
                            run.trigger(),
                            run.requestedBy(),
                            null,
                            run.draftVersion(),
                            run.conflict(),
                            run.shortages(),
                            run.feasible(),
                            run.elapsedMs(),
                            run.failure(),
                            run.attempts(),
                            run.leaseUntil(),
                            run.createdAt(),
                            run.queuedAt(),
                            run.startedAt(),
                            run.finishedAt()));
        }
    }

    /** 시험이 상태를 바로 본다. */
    public synchronized List<RosterSolveRun> all() {
        return new ArrayList<>(runs.values());
    }

    private static RosterSolveRun with(
            RosterSolveRun run,
            RunStatus status,
            Instant leaseUntil,
            int attempts,
            String failure,
            Instant finishedAt) {
        return new RosterSolveRun(
                run.id(),
                run.rosterId(),
                run.kind(),
                status,
                run.outcome(),
                run.options(),
                run.trigger(),
                run.requestedBy(),
                run.inputHash(),
                run.draftVersion(),
                run.conflict(),
                run.shortages(),
                run.feasible(),
                run.elapsedMs(),
                failure == null ? run.failure() : failure,
                attempts,
                leaseUntil,
                run.createdAt(),
                run.queuedAt(),
                run.startedAt(),
                finishedAt == null ? run.finishedAt() : finishedAt);
    }
}
