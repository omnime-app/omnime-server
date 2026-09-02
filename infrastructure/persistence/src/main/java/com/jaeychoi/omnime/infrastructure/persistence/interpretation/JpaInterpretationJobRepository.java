package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaInterpretationJobRepository implements InterpretationJobRepository {

    private final InterpretationJobJpaRepository jobs;

    @Override
    public InterpretationJob save(InterpretationJob job) {
        return jobs.saveAndFlush(InterpretationJobEntity.from(job)).toDomain();
    }

    /**
     * 같은 원본 메시지의 잡은 하나뿐이다. 판정은 미리 보는 검사가 아니라 부분 유니크 인덱스가 한다 —
     * 제공자가 같은 이벤트를 동시에 두 번 보내면 검사는 둘 다 통과한다.
     */
    @Override
    public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
        try {
            return Optional.of(save(job));
        } catch (DataIntegrityViolationException alreadyQueued) {
            return Optional.empty();
        }
    }

    @Override
    public long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt) {
        return jobs.countCharged(userId, startsAt.atOffset(ZoneOffset.UTC), resetsAt.atOffset(ZoneOffset.UTC));
    }

    @Override
    public List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit) {
        return jobs.findHeldPage(userId, afterId, PageRequest.ofSize(limit)).stream()
                .map(InterpretationJobEntity::toDomain)
                .toList();
    }

    @Override
    public long countHeld(UUID userId) {
        return jobs.countByUserIdAndStatus(userId, InterpretationJobStatus.HELD);
    }

    @Override
    public void deleteById(UUID id) {
        jobs.deleteById(id);
    }

    @Override
    public Optional<InterpretationJob> findById(UUID id) {
        return jobs.findById(id).map(InterpretationJobEntity::toDomain);
    }

    @Override
    public Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId) {
        return jobs.findByIdAndUserId(id, userId).map(InterpretationJobEntity::toDomain);
    }

    @Override
    public boolean claim(UUID id, Instant startedAt) {
        return jobs.claim(id, atUtc(startedAt)) == 1;
    }

    @Override
    public boolean release(UUID id, String lastError) {
        return jobs.release(id, lastError) == 1;
    }

    @Override
    public void finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
        jobs.finish(id, InterpretationJobStatus.DONE.name(), interpretationId, null, null, atUtc(finishedAt));
    }

    @Override
    public void finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
        jobs.finish(
                id,
                InterpretationJobStatus.NO_SCHEDULE.name(),
                null,
                null,
                reason == null ? null : reason.name(),
                atUtc(finishedAt));
    }

    @Override
    public void finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
        jobs.finish(
                id,
                InterpretationJobStatus.FAILED.name(),
                null,
                lastError,
                reason == null ? null : reason.name(),
                atUtc(finishedAt));
    }

    @Override
    public Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(
            UUID userId, Collection<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Optional.empty();
        }
        return jobs.findByUserIdAndInterpretationIdIn(userId, interpretationIds).stream()
                .findFirst()
                .map(InterpretationJobEntity::toDomain);
    }

    /**
     * 직접 입력의 출처 목록이 비면 부정 조건이 없는 질의가 되어 잡담까지 기록에 오른다. 도메인이
     * 하나도 알려주지 않는 상황은 정상이 아니므로, 여는 대신 닫는다.
     */
    @Override
    public List<InterpretationJob> findHistoryPage(
            UUID userId,
            Collection<String> directSources,
            InterpretationJobStatus statusForOthers,
            UUID afterId,
            int limit) {
        if (directSources.isEmpty()) {
            return List.of();
        }
        return jobs
                .findHistoryPage(userId, directSources, statusForOthers.name(), afterId, PageRequest.ofSize(limit))
                .stream()
                .map(InterpretationJobEntity::toDomain)
                .toList();
    }

    @Override
    public Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds) {
        if (jobIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jobs.findAlreadyRetried(userId, jobIds));
    }

    @Override
    public List<UUID> findStalePending(Instant createdBefore, int limit) {
        return jobs.findStalePending(atUtc(createdBefore), PageRequest.ofSize(limit));
    }

    @Override
    public List<UUID> findStaleRunning(Instant startedBefore, int limit) {
        return jobs.findStaleRunning(atUtc(startedBefore), PageRequest.ofSize(limit));
    }

    @Override
    public List<InterpretationJob> failExhausted(int maxAttempts, Instant finishedAt, int limit) {
        return fail(
                jobs.findExhausted(maxAttempts, PageRequest.ofSize(limit)),
                InterpretationFailureReason.PROVIDER_FAILED,
                "retry limit of " + maxAttempts + " reached",
                finishedAt);
    }

    @Override
    public List<InterpretationJob> failExpired(Instant queuedBefore, Instant finishedAt, int limit) {
        return fail(
                jobs.findExpired(atUtc(queuedBefore), PageRequest.ofSize(limit)),
                InterpretationFailureReason.TIMED_OUT,
                "not finished in time",
                finishedAt);
    }

    /**
     * 읽은 뒤 고정한다. <b>돌려주는 것은 고정하기 전에 읽은 모습</b>이고, 부르는 쪽은 그것으로 사용자에게
     * 알린다 — 필요한 값은 id와 소유자뿐이라 상태가 옛것이어도 상관없다.
     */
    private List<InterpretationJob> fail(
            List<InterpretationJobEntity> found,
            InterpretationFailureReason reason,
            String lastError,
            Instant finishedAt) {
        if (found.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = found.stream().map(entity -> entity.toDomain().id()).toList();
        jobs.failAll(ids, reason.name(), lastError, atUtc(finishedAt));
        return found.stream().map(InterpretationJobEntity::toDomain).toList();
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
