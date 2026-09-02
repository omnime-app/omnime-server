package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 테스트 전용 인메모리 구현. 실제 어댑터가 SQL로 지켜야 할 계약을 그대로 흉내낸다 — 특히
 * {@link #claim}이 {@code PENDING}일 때만 성공하고 시도 횟수를 함께 올리는 것.
 */
public final class InMemoryInterpretationJobs implements InterpretationJobRepository {

    private final Map<UUID, InterpretationJob> stored = new LinkedHashMap<>();

    @Override
    public List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit) {
        return held(userId)
                .filter(job -> afterId == null || job.id().compareTo(afterId) < 0)
                .limit(limit)
                .toList();
    }

    @Override
    public long countHeld(UUID userId) {
        return held(userId).count();
    }

    private java.util.stream.Stream<InterpretationJob> held(UUID userId) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job -> job.status() == InterpretationJobStatus.HELD)
                .sorted(java.util.Comparator.comparing(InterpretationJob::id).reversed());
    }

    @Override
    public void deleteById(UUID id) {
        stored.remove(id);
    }

    /**
     * 실제 어댑터와 같은 계약이라야 상한 시험이 뜻을 갖는다 — 연동 유입은 빠지고, 재시도는 원본이
     * 어디서 왔든 들어오며, 상태는 가리지 않는다.
     */
    @Override
    public long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job -> job.chargedAt() != null)
                .filter(job -> !job.chargedAt().isBefore(startsAt))
                .filter(job -> job.chargedAt().isBefore(resetsAt))
                .count();
    }

    @Override
    public InterpretationJob save(InterpretationJob job) {
        stored.put(job.id(), job);
        return job;
    }

    @Override
    public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
        boolean duplicate = job.sourceMessageId() != null
                && stored.values().stream()
                        .anyMatch(existing -> job.sourceMessageId().equals(existing.sourceMessageId()));
        return duplicate ? Optional.empty() : Optional.of(save(job));
    }

    @Override
    public Optional<InterpretationJob> findById(UUID id) {
        return Optional.ofNullable(stored.get(id));
    }

    @Override
    public Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId) {
        return findById(id).filter(job -> job.userId().equals(userId));
    }

    @Override
    public synchronized boolean claim(UUID id, Instant startedAt) {
        InterpretationJob job = stored.get(id);
        if (job == null || job.status() != InterpretationJobStatus.PENDING) {
            return false;
        }
        stored.put(
                id, with(job, InterpretationJobStatus.RUNNING, job.attempts() + 1, job.lastError(), startedAt, null));
        return true;
    }

    @Override
    public synchronized boolean release(UUID id, String lastError) {
        InterpretationJob job = stored.get(id);
        if (job == null || job.status() != InterpretationJobStatus.RUNNING) {
            return false;
        }
        stored.put(id, with(job, InterpretationJobStatus.PENDING, job.attempts(), lastError, job.startedAt(), null));
        return true;
    }

    @Override
    public void finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
        InterpretationJob job = stored.get(id);
        stored.put(
                id,
                new InterpretationJob(
                        job.id(),
                        job.userId(),
                        job.inputSource(),
                        job.inputText(),
                        job.inputObjectKeys(),
                        job.sourceMessageId(),
                        job.retriedFromJobId(),
                        job.retryDepth(),
                        InterpretationJobStatus.DONE,
                        job.attempts(),
                        null,
                        null,
                        interpretationId,
                        job.createdAt(),
                        job.chargedAt(),
                        job.queuedAt(),
                        job.startedAt(),
                        finishedAt));
    }

    @Override
    public void finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
        InterpretationJob job = stored.get(id);
        stored.put(
                id,
                with(
                        job,
                        InterpretationJobStatus.NO_SCHEDULE,
                        job.attempts(),
                        null,
                        reason,
                        job.startedAt(),
                        finishedAt));
    }

    @Override
    public void finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
        InterpretationJob job = stored.get(id);
        stored.put(
                id,
                with(
                        job,
                        InterpretationJobStatus.FAILED,
                        job.attempts(),
                        lastError,
                        reason,
                        job.startedAt(),
                        finishedAt));
    }

    @Override
    public Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(
            UUID userId, Collection<UUID> interpretationIds) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId)
                        && job.interpretationId() != null
                        && interpretationIds.contains(job.interpretationId()))
                .findFirst();
    }

    /** 실제 어댑터의 질의와 같은 규칙이다 — 직접 입력은 전부, 그 밖의 출처는 그 상태인 것만. */
    @Override
    public List<InterpretationJob> findHistoryPage(
            UUID userId,
            Collection<String> directSources,
            InterpretationJobStatus statusForOthers,
            UUID afterId,
            int limit) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job -> directSources.contains(job.inputSource()) || job.status() == statusForOthers)
                .filter(job -> afterId == null || UuidV7.compare(job.id(), afterId) < 0)
                .sorted((left, right) -> UuidV7.compare(right.id(), left.id()))
                .limit(limit)
                .toList();
    }

    @Override
    public Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId) && job.retriedFromJobId() != null)
                .filter(job -> jobIds.contains(job.retriedFromJobId()))
                // 빈손으로 끝난 재시도는 세지 않는다. 계약은 InterpretationJobRepository에 적혀 있다.
                .filter(job -> job.status() != InterpretationJobStatus.NO_SCHEDULE
                        && job.status() != InterpretationJobStatus.FAILED)
                .map(InterpretationJob::retriedFromJobId)
                .collect(java.util.stream.Collectors.toSet());
    }

    @Override
    public List<UUID> findStalePending(Instant createdBefore, int limit) {
        return staleIds(
                job -> job.status() == InterpretationJobStatus.PENDING
                        && job.createdAt().isBefore(createdBefore),
                limit);
    }

    @Override
    public List<UUID> findStaleRunning(Instant startedBefore, int limit) {
        return staleIds(
                job -> job.status() == InterpretationJobStatus.RUNNING
                        && job.startedAt() != null
                        && job.startedAt().isBefore(startedBefore),
                limit);
    }

    @Override
    public List<InterpretationJob> failExhausted(int maxAttempts, Instant finishedAt, int limit) {
        return failAll(
                job -> job.attempts() >= maxAttempts,
                InterpretationFailureReason.PROVIDER_FAILED,
                "attempts exhausted",
                finishedAt,
                limit);
    }

    @Override
    public List<InterpretationJob> failExpired(Instant queuedBefore, Instant finishedAt, int limit) {
        return failAll(
                // 만든 때가 아니라 큐에 들어간 때다. 보류를 푼 잡은 만든 때가 한참 전이라,
                // 그것으로 재면 실리자마자 예산을 넘긴 것으로 보인다.
                job -> job.queuedAt() != null && job.queuedAt().isBefore(queuedBefore),
                InterpretationFailureReason.TIMED_OUT,
                "not finished in time",
                finishedAt,
                limit);
    }

    private List<InterpretationJob> failAll(
            java.util.function.Predicate<InterpretationJob> match,
            InterpretationFailureReason reason,
            String lastError,
            Instant finishedAt,
            int limit) {
        List<InterpretationJob> found = stored.values().stream()
                .filter(job -> !job.status().terminal())
                .filter(match)
                .sorted(Comparator.comparing(InterpretationJob::createdAt))
                .limit(limit)
                .toList();
        found.forEach(job -> finishFailed(job.id(), reason, lastError, finishedAt));
        return found;
    }

    private List<UUID> staleIds(java.util.function.Predicate<InterpretationJob> match, int limit) {
        List<InterpretationJob> found = new ArrayList<>(stored.values());
        return found.stream()
                .filter(match)
                .sorted(Comparator.comparing(InterpretationJob::createdAt))
                .limit(limit)
                .map(InterpretationJob::id)
                .toList();
    }

    private static InterpretationJob with(
            InterpretationJob job,
            InterpretationJobStatus status,
            int attempts,
            String lastError,
            Instant startedAt,
            Instant finishedAt) {
        return with(job, status, attempts, lastError, job.failureReason(), startedAt, finishedAt);
    }

    private static InterpretationJob with(
            InterpretationJob job,
            InterpretationJobStatus status,
            int attempts,
            String lastError,
            InterpretationFailureReason failureReason,
            Instant startedAt,
            Instant finishedAt) {
        return new InterpretationJob(
                job.id(),
                job.userId(),
                job.inputSource(),
                job.inputText(),
                job.inputObjectKeys(),
                job.sourceMessageId(),
                job.retriedFromJobId(),
                job.retryDepth(),
                status,
                attempts,
                lastError,
                failureReason,
                job.interpretationId(),
                job.createdAt(),
                job.chargedAt(),
                job.queuedAt(),
                startedAt,
                finishedAt);
    }
}
