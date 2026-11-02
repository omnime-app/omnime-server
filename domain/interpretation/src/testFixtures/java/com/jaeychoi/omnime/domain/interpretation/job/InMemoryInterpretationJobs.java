package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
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
    public List<UUID> findUserIdsWithHeldJobs(int limit) {
        return stored.values().stream()
                .filter(job -> job.status() == InterpretationJobStatus.HELD)
                .map(InterpretationJob::userId)
                .distinct()
                .sorted()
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
    public synchronized InterpretationJob save(InterpretationJob job) {
        // 실제 어댑터의 유일 색인(한 요청은 한 번만 이어 찾는다)과 같다.
        if (job.continuation()
                && stored.values().stream()
                        .anyMatch(other -> !other.id().equals(job.id())
                                && other.status() != InterpretationJobStatus.FAILED
                                && job.continuesRequestId().equals(other.continuesRequestId()))) {
            throw new InterpretationContinuationException(
                    job.continuesRequestId(), InterpretationContinuationException.Reason.ALREADY_CONTINUED);
        }
        stored.put(job.id(), job);
        return job;
    }

    @Override
    public synchronized boolean recordContinueAfter(UUID id, Instant continueAfter) {
        InterpretationJob job = stored.get(id);
        if (job == null || job.status() != InterpretationJobStatus.RUNNING) {
            return false;
        }
        stored.put(
                id,
                new InterpretationJob(
                        job.id(),
                        job.userId(),
                        job.inputSource(),
                        job.messages(),
                        job.roomOrigin(),
                        job.retriedFromJobId(),
                        job.retryDepth(),
                        job.status(),
                        job.attempts(),
                        job.lastError(),
                        job.failureReason(),
                        job.interpretationId(),
                        job.createdAt(),
                        job.chargedAt(),
                        job.queuedAt(),
                        job.startedAt(),
                        job.finishedAt(),
                        job.purpose(),
                        job.targetScheduleId(),
                        job.acceptsStepEdits(),
                        job.acceptsRenames(),
                        job.continuesRequestId(),
                        continueAfter));
        return true;
    }

    @Override
    public synchronized boolean hasContinuation(UUID requestId) {
        return stored.values().stream()
                .anyMatch(job ->
                        requestId.equals(job.continuesRequestId()) && job.status() != InterpretationJobStatus.FAILED);
    }

    @Override
    public synchronized Set<UUID> findContinued(UUID userId, Collection<UUID> jobIds) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId) && job.continuesRequestId() != null)
                .filter(job -> job.status() != InterpretationJobStatus.FAILED)
                .map(InterpretationJob::continuesRequestId)
                .filter(jobIds::contains)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** 비용은 이 대역이 모른다(사용량 장부가 없다). 예산 판정은 Postgres 경계 시험이 맡는다. */
    @Override
    public synchronized Optional<InterpretationJob> saveReceivedIfWithinBudget(
            InterpretationJob job, Instant startsAt, Instant resetsAt, AiCostBudget budget) {
        return saveIfAbsent(job);
    }

    @Override
    public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
        return stored.values().stream().anyMatch(existing -> sameRoomSource(existing, job))
                ? Optional.empty()
                : Optional.of(save(job));
    }

    /** 실제 저장소의 유니크 인덱스 둘 — 받아 둔 메시지는 말 하나에만, 묶음은 연동마다 잡 하나에만. */
    private static boolean sameRoomSource(InterpretationJob existing, InterpretationJob job) {
        if (job.roomOrigin() == null || existing.roomOrigin() == null) {
            return false;
        }
        boolean sameBundle = job.roomOrigin().bundled()
                && job.roomOrigin().bundleId().equals(existing.roomOrigin().bundleId())
                && job.roomOrigin().connectionId().equals(existing.roomOrigin().connectionId());
        return sameBundle
                || existing.messages().stream()
                        .map(InterpretationMessage::post)
                        .filter(Objects::nonNull)
                        .anyMatch(post -> job.messages().stream()
                                .map(InterpretationMessage::post)
                                .filter(Objects::nonNull)
                                .anyMatch(other -> other.receivedMessageId().equals(post.receivedMessageId())));
    }

    /**
     * 세는 것과 쓰는 것을 갈라 놓지 않는다. 실제 어댑터는 사용자별 자문 잠금 안에서 두 문장을 잇고,
     * 여기서는 {@code synchronized}가 같은 자리를 맡는다 — 상한 시험이 어느 구현에서도 같은 답을
     * 봐야 뜻이 있다.
     *
     * <p>재시도 링크의 유일함도 함께 본다. 실제로는 부분 유니크 인덱스가 잡으므로 저장을 시도한 뒤에
     * 걸리고, 진 요청은 도메인 예외로 돌아온다.
     */
    @Override
    public synchronized Optional<InterpretationJob> saveIfWithinQuota(
            InterpretationJob job, int limit, Instant startsAt, Instant resetsAt) {
        if (analysisInProgress(job)) {
            throw new AnalysisInProgressException(job.targetScheduleId());
        }
        if (countChargedWithin(job.userId(), startsAt, resetsAt) >= limit) {
            return Optional.empty();
        }
        for (InterpretationMessage message : job.messages()) {
            if (message.clientMessageId() != null
                    && findByClientMessageId(job.userId(), message.clientMessageId())
                            .isPresent()) {
                throw new DuplicateInterpretationMessageException(
                        message.clientMessageId(), new IllegalStateException("client message id already taken"));
            }
        }
        if (job.retriedFromJobId() != null && retryLinkTaken(job.retriedFromJobId())) {
            throw new InterpretationJobNotRetryableException(
                    job.retriedFromJobId(), new IllegalStateException("retry link already taken"));
        }
        return Optional.of(save(job));
    }

    /** 어댑터와 같은 조건 — 같은 사람·같은 일정의 분석이 대기·실행 중이다. 이 잡 자신(보관함에서 푸는 잡)은 빼고 본다. */
    private boolean analysisInProgress(InterpretationJob job) {
        return job.purpose() == InterpretationPurpose.ANALYZE
                && stored.values().stream()
                        .filter(existing -> !existing.id().equals(job.id()))
                        .filter(existing -> existing.userId().equals(job.userId()))
                        .filter(existing -> existing.purpose() == InterpretationPurpose.ANALYZE)
                        .filter(existing -> job.targetScheduleId() != null
                                && job.targetScheduleId().equals(existing.targetScheduleId()))
                        .anyMatch(existing -> existing.status() == InterpretationJobStatus.PENDING
                                || existing.status() == InterpretationJobStatus.RUNNING);
    }

    /**
     * 인덱스의 조건과 같다 — 빈손으로 끝난 재시도는 자리를 비운다. {@code findAlreadyRetried}가 세는
     * 범위와도 같아야 한다. 어긋나면 검사는 통과시키고 저장이 죽는 잡이 생긴다.
     */
    private boolean retryLinkTaken(UUID originalJobId) {
        return stored.values().stream()
                .filter(existing -> originalJobId.equals(existing.retriedFromJobId()))
                .anyMatch(existing -> existing.status() != InterpretationJobStatus.NO_SCHEDULE
                        && existing.status() != InterpretationJobStatus.FAILED);
    }

    /** 이 대역은 한 스레드씩 줄 세우는 자리({@code synchronized})가 따로 있어 잡을 것이 없다. */
    @Override
    public void lockQuota(UUID userId) {}

    /** 실제 어댑터는 사용자별 자문 잠금을 트랜잭션 끝까지 잡는다. 여기서는 {@code synchronized}가 같은 자리를 맡는다(재진입된다). */
    @Override
    public synchronized <T> T withQuotaLock(UUID userId, Supplier<T> work) {
        return work.get();
    }

    /** 줄에 선 차례 — 한도를 깎은 때, 같으면 id. 어댑터의 정렬과 같다. */
    @Override
    public synchronized List<InterpretationJob> findWaiting(UUID userId) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job -> job.status() == InterpretationJobStatus.WAITING)
                .sorted(Comparator.comparing(InterpretationJob::chargedAt).thenComparing(InterpretationJob::id))
                .toList();
    }

    /** 어댑터는 SQL로 가르고, 여기는 도메인의 판정 그 자체를 쓴다. 둘이 같은지는 Postgres 시험이 본다. */
    @Override
    public synchronized boolean hasConversationInFlight(UUID userId) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job -> job.status().awaitingWorker())
                .anyMatch(InterpretationJob::conversational);
    }

    @Override
    public synchronized boolean promote(UUID id, Instant queuedAt) {
        InterpretationJob job = stored.get(id);
        if (job == null || job.status() != InterpretationJobStatus.WAITING) {
            return false;
        }
        stored.put(
                id,
                new InterpretationJob(
                        job.id(),
                        job.userId(),
                        job.inputSource(),
                        job.messages(),
                        job.roomOrigin(),
                        job.retriedFromJobId(),
                        job.retryDepth(),
                        InterpretationJobStatus.PENDING,
                        job.attempts(),
                        job.lastError(),
                        job.failureReason(),
                        job.interpretationId(),
                        job.createdAt(),
                        job.chargedAt(),
                        queuedAt,
                        job.startedAt(),
                        job.finishedAt(),
                        job.purpose(),
                        job.targetScheduleId(),
                        job.acceptsStepEdits(),
                        job.acceptsRenames(),
                        job.continuesRequestId(),
                        job.continueAfter()));
        return true;
    }

    @Override
    public synchronized List<UUID> findUserIdsWithIdleWaiting(int limit) {
        return stored.values().stream()
                .filter(job -> job.status() == InterpretationJobStatus.WAITING)
                .sorted(Comparator.comparing(InterpretationJob::chargedAt))
                .map(InterpretationJob::userId)
                .distinct()
                .filter(userId -> !hasConversationInFlight(userId))
                .limit(limit)
                .toList();
    }

    @Override
    public Optional<InterpretationJob> findByClientMessageId(UUID userId, UUID clientMessageId) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(job ->
                        job.messages().stream().anyMatch(message -> clientMessageId.equals(message.clientMessageId())))
                .findFirst();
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

    /** 실제 어댑터처럼 {@code RUNNING}일 때만 고친다. 0행이면 이 잡은 이미 다른 곳에서 끝나 있었다. */
    @Override
    public synchronized boolean finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
        InterpretationJob job = running(id);
        if (job == null) {
            return false;
        }
        stored.put(
                id,
                new InterpretationJob(
                        job.id(),
                        job.userId(),
                        job.inputSource(),
                        job.messages(),
                        job.roomOrigin(),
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
                        finishedAt,
                        job.purpose(),
                        job.targetScheduleId(),
                        job.acceptsStepEdits(),
                        job.acceptsRenames(),
                        job.continuesRequestId(),
                        job.continueAfter()));
        return true;
    }

    @Override
    public synchronized boolean finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
        InterpretationJob job = running(id);
        if (job == null) {
            return false;
        }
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
        return true;
    }

    @Override
    public synchronized boolean finishFailed(
            UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
        InterpretationJob job = running(id);
        if (job == null) {
            return false;
        }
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
        return true;
    }

    private InterpretationJob running(UUID id) {
        InterpretationJob job = stored.get(id);
        return job != null && job.status() == InterpretationJobStatus.RUNNING ? job : null;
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

    /** 어댑터는 SQL로 가르고, 여기는 도메인의 판정 그 자체를 쓴다. 둘이 같은지는 Postgres 시험이 본다. */
    @Override
    public List<InterpretationJob> findTeamRoomPage(
            Collection<UUID> teamIds, Collection<UUID> hiddenOwners, Instant since, UUID afterId, int limit) {
        return stored.values().stream()
                .filter(job -> job.roomOrigin() != null
                        && teamIds.contains(job.roomOrigin().teamId()))
                .filter(job -> job.retriedFromJobId() == null && job.interpretationId() != null)
                .filter(job -> !hiddenOwners.contains(job.userId()))
                .filter(job -> !job.createdAt().isBefore(since))
                .filter(job -> afterId == null || UuidV7.compare(job.id(), afterId) < 0)
                .sorted((left, right) -> UuidV7.compare(right.id(), left.id()))
                .limit(limit)
                .toList();
    }

    @Override
    public List<InterpretationJob> findConversationPage(UUID userId, Instant since, UUID afterId, int limit) {
        return stored.values().stream()
                .filter(job -> job.userId().equals(userId))
                .filter(InterpretationJob::shownInConversation)
                .filter(job -> !job.createdAt().isBefore(since))
                .filter(job -> afterId == null || UuidV7.compare(job.id(), afterId) < 0)
                .sorted((left, right) -> UuidV7.compare(right.id(), left.id()))
                .limit(limit)
                .toList();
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

    /** 만든 때가 아니라 큐에 들어간 때다. 보관함에서 방금 푼 잡은 만든 때가 한참 전이라 곧장 유실로 보인다. */
    @Override
    public List<UUID> findStalePending(Instant queuedBefore, int limit) {
        return staleIds(
                job -> job.status() == InterpretationJobStatus.PENDING
                        && job.queuedAt() != null
                        && job.queuedAt().isBefore(queuedBefore),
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
                // 돌고 있는 시도는 건드리지 않는다. 계약은 InterpretationJobRepository에 적혀 있다.
                job -> job.status() == InterpretationJobStatus.PENDING && job.attempts() >= maxAttempts,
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
                .filter(job -> job.status().awaitingWorker())
                .filter(match)
                .sorted(Comparator.comparing(InterpretationJob::createdAt))
                .limit(limit)
                .toList();
        // 실제 어댑터의 벌크 UPDATE와 같다 — 상태가 PENDING이든 RUNNING이든 고치고, 이미 적힌
        // 원문은 덮지 않는다(COALESCE). 한 건씩 끝내는 finish*와는 다른 문장이다.
        found.forEach(job -> stored.put(
                job.id(),
                with(
                        job,
                        InterpretationJobStatus.FAILED,
                        job.attempts(),
                        job.lastError() == null ? lastError : job.lastError(),
                        reason,
                        job.startedAt(),
                        finishedAt)));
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
                job.messages(),
                job.roomOrigin(),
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
                finishedAt,
                job.purpose(),
                job.targetScheduleId(),
                job.acceptsStepEdits(),
                job.acceptsRenames(),
                job.continuesRequestId(),
                job.continueAfter());
    }
}
