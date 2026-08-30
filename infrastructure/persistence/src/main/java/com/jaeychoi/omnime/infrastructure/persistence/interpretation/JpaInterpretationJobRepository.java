package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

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
        jobs.finish(id, InterpretationJobStatus.DONE.name(), interpretationId, null, atUtc(finishedAt));
    }

    @Override
    public void finishNoSchedule(UUID id, Instant finishedAt) {
        jobs.finish(id, InterpretationJobStatus.NO_SCHEDULE.name(), null, null, atUtc(finishedAt));
    }

    @Override
    public void finishFailed(UUID id, String lastError, Instant finishedAt) {
        jobs.finish(id, InterpretationJobStatus.FAILED.name(), null, lastError, atUtc(finishedAt));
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
    public int failExhausted(int maxAttempts, Instant finishedAt) {
        return jobs.failExhausted(maxAttempts, atUtc(finishedAt));
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
