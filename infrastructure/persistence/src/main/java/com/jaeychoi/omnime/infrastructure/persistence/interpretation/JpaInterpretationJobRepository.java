package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiCostBudget;
import com.jaeychoi.omnime.domain.interpretation.job.AnalysisInProgressException;
import com.jaeychoi.omnime.domain.interpretation.job.DuplicateInterpretationMessageException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationContinuationException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationFailureReason;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotRetryableException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobRepository;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobStatus;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationPurpose;
import com.jaeychoi.omnime.domain.interpretation.job.RoomOrigin;
import com.jaeychoi.omnime.domain.interpretation.job.RoomPost;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * {@code @Transactional} 대신 {@link TransactionTemplate}를 쓴다. 애너테이션은 CGLIB 프록시를
 * 요구해서 이 클래스가 {@code final}일 수 없게 만든다 — 포트 구현을 final로 유지하는 쪽을 택했다.
 */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaInterpretationJobRepository implements InterpretationJobRepository {

    /**
     * 자문 잠금의 이름 공간. 같은 DB에서 다른 목적의 자문 잠금이 생겨도 키가 겹치지 않게 한다.
     * 값 자체에 뜻은 없고 이 저장소 안에서 유일하기만 하면 된다.
     */
    private static final int QUOTA_LOCK_NAMESPACE = 20260904;

    /** 한 요청은 한 번만 이어 찾는다 — 마이그레이션 photo_continuation의 부분 유일 색인. */
    private static final String CONTINUES_ONCE = "ux_interpretation_jobs_continues_once";

    private static boolean violates(DataIntegrityViolationException conflict, String constraint) {
        String message = conflict.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraint);
    }

    private final InterpretationJobJpaRepository jobs;

    /** 잡에 담긴 말. 잡과 따로 두는 이유는 {@link InterpretationJobMessageEntity}에 적어 뒀다. */
    private final InterpretationJobMessageJpaRepository messages;

    private final TransactionTemplate transactions;

    /**
     * 잡을 쓰고 <b>새로 붙은 말만</b> 넣는다. 말은 한 번 쓰면 바뀌지 않으므로 이미 들어 있는 차례까지는 건너뛴다 — 보관함에서
     * 풀 때처럼 같은 잡을 다시 저장해도 말이 두 벌이 되지 않는다.
     *
     * <p>잡과 말을 <b>한 트랜잭션에</b> 넣는다. 부르는 쪽 트랜잭션이 있으면 그 안에서, 없으면 여기서 연다 — 말 없이 잡만 남으면
     * 읽을 때 "말이 하나는 있다"는 약속이 깨진다.
     */
    @Override
    public InterpretationJob save(InterpretationJob job) {
        return transactions.execute(status -> {
            InterpretationJobEntity saved;
            try {
                saved = jobs.saveAndFlush(InterpretationJobEntity.from(job));
            } catch (DataIntegrityViolationException conflict) {
                if (job.continuation() && violates(conflict, CONTINUES_ONCE)) {
                    // 한도 잠금 안에서 먼저 보고 오므로 정상 경로에서는 일어나지 않는다. 그래도 걸리면 판정은 DB가 한다.
                    throw new InterpretationContinuationException(
                            job.continuesRequestId(),
                            InterpretationContinuationException.Reason.ALREADY_CONTINUED,
                            conflict);
                }
                throw conflict;
            }
            List<InterpretationMessage> said = job.messages();
            int stored = Math.toIntExact(messages.countByJobId(job.id()));
            if (stored < said.size()) {
                messages.saveAllAndFlush(IntStream.range(stored, said.size())
                        .mapToObj(seq -> InterpretationJobMessageEntity.of(job.id(), job.userId(), seq, said.get(seq)))
                        .toList());
            }
            return saved.toDomain(said);
        });
    }

    /** 잡 하나와 그 말. */
    private InterpretationJob toDomain(InterpretationJobEntity job) {
        return toDomain(List.of(job)).getFirst();
    }

    /**
     * 잡 여럿과 그 말. <b>말은 잡 id 묶음 하나로 한 번에 읽는다</b> — 기록·보관함 한 페이지가 잡마다 따로 물으면 N+1이다.
     *
     * <p>말이 하나도 없는 잡은 없다(마이그레이션이 옛 잡마다 하나를 옮겼고, 저장이 잡과 말을 한 트랜잭션에 넣는다). 그런 행이
     * 보이면 도메인이 거절한다 — 빈 요청을 조용히 그려 내지 않는다.
     */
    private List<InterpretationJob> toDomain(List<InterpretationJobEntity> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<InterpretationMessage>> said =
                messages
                        .findByJobIds(
                                found.stream().map(InterpretationJobEntity::id).toList())
                        .stream()
                        .collect(Collectors.groupingBy(
                                InterpretationJobMessageEntity::jobId,
                                Collectors.mapping(InterpretationJobMessageEntity::toDomain, Collectors.toList())));
        return found.stream()
                .map(job -> job.toDomain(said.getOrDefault(job.id(), List.of())))
                .toList();
    }

    @Override
    public void lockQuota(UUID userId) {
        transactions.executeWithoutResult(status -> jobs.lockQuota(QUOTA_LOCK_NAMESPACE, userId.hashCode()));
    }

    /**
     * 잠금과 일을 한 트랜잭션에 넣는다. 부르는 쪽 트랜잭션이 있으면 그 안에서(잠금은 그 트랜잭션이 끝날 때 풀린다), 없으면 여기서
     * 연다 — 워커와 스윕은 트랜잭션 없이 부르므로, 따로 열지 않으면 잠금이 잡자마자 풀린다.
     */
    @Override
    public <T> T withQuotaLock(UUID userId, Supplier<T> work) {
        return transactions.execute(status -> {
            jobs.lockQuota(QUOTA_LOCK_NAMESPACE, userId.hashCode());
            return work.get();
        });
    }

    @Override
    public List<InterpretationJob> findWaiting(UUID userId) {
        return toDomain(jobs.findWaiting(userId));
    }

    /** 대화 요청을 가르는 조건은 {@link InterpretationJob#conversational}을 SQL로 옮긴 것이다. 출처 목록은 도메인이 준다. */
    @Override
    public boolean hasConversationInFlight(UUID userId) {
        return jobs.existsConversationInFlight(userId, InterpretationSource.inAppValues());
    }

    @Override
    public boolean promote(UUID id, Instant queuedAt) {
        return jobs.promote(id, atUtc(queuedAt)) == 1;
    }

    @Override
    public List<UUID> findUserIdsWithIdleWaiting(int limit) {
        return jobs.findUserIdsWithIdleWaiting(InterpretationSource.inAppValues(), limit);
    }

    @Override
    public Optional<InterpretationJob> findByClientMessageId(UUID userId, UUID clientMessageId) {
        return messages.findByUserIdAndClientMessageId(userId, clientMessageId)
                .flatMap(message -> jobs.findById(message.jobId()))
                .map(this::toDomain);
    }

    /**
     * 같은 방 글·같은 묶음(× 연동)의 잡은 하나뿐이다. 판정은 미리 보는 검사가 아니라 부분 유니크 인덱스 둘이 한다 — 제공자가 같은
     * 이벤트를 동시에 두 번 보내면 검사는 둘 다 통과한다.
     */
    @Override
    public Optional<InterpretationJob> saveIfAbsent(InterpretationJob job) {
        try {
            return Optional.of(save(job));
        } catch (DataIntegrityViolationException alreadyQueued) {
            return Optional.empty();
        }
    }

    /**
     * 한도를 세는 것과 잡을 남기는 것을 한 트랜잭션에 넣고, 그 앞에 사용자별 자문 잠금을 건다.
     *
     * <p><b>여기만 잠금인 이유.</b> 다른 경합은 이미 존재하는 행을 두고 다투므로 조건부 UPDATE나
     * 유니크 인덱스가 답을 낼 수 있다. 한도는 <b>아직 존재하지 않는 행의 개수</b>를 두고 다투는
     * 것이라 가리킬 행이 없다. READ COMMITTED에서는 서로의 커밋 전 INSERT가 보이지 않으므로
     * "세고 나서 넣는다"는 몇 번을 겹쳐도 같은 답을 본다.
     *
     * <p><b>초과를 0으로 둔다.</b> 예전에는 이 창을 "한두 건은 더 통과할 수 있다"로 받아들였는데,
     * 통과하는 양이 부르는 쪽의 스레드 수라 우리가 정하는 값이 아니었다 -- 상한 3에 여덟을 밀어 넣으면
     * 열 건이 지나갔고, 그 하나하나가 모델 호출이다. 잠그는 범위는 사용자 하나이고 그 안에서 하는
     * 일은 세기 한 번과 INSERT 한 번뿐이라, 다른 사용자는 서로 기다리지 않는다.
     *
     * <p>재시도 잡이 유니크 인덱스에 걸리면 도메인 예외로 바꿔 올린다. 빈 값은 "한도가 없다"는 뜻
     * 하나만 가져야 부르는 쪽이 402와 409를 가릴 수 있다.
     */
    @Override
    public Optional<InterpretationJob> saveIfWithinQuota(
            InterpretationJob job, int limit, Instant startsAt, Instant resetsAt) {
        return transactions.execute(status -> {
            jobs.lockQuota(QUOTA_LOCK_NAMESPACE, job.userId().hashCode());
            // 같은 일정의 분석이 이미 돌고 있으면 세기 전에 끝낸다 — 두 번 누른 쪽이 한도를 깎지 않게. 같은 사람의 요청은
            // 이 잠금이 줄 세우므로 먼저 보는 검사가 여기서는 경합 없이 맞다(부분 유니크 인덱스를 쓰지 않은 까닭은
            // 보관함에서 푸는 잡이 그 인덱스에 걸려 풀리지 않게 되기 때문이다).
            if (job.purpose() == InterpretationPurpose.ANALYZE
                    && job.targetScheduleId() != null
                    && jobs.existsActiveAnalysis(job.userId(), job.targetScheduleId(), job.id())) {
                throw new AnalysisInProgressException(job.targetScheduleId());
            }
            if (countChargedWithin(job.userId(), startsAt, resetsAt) >= limit) {
                return Optional.empty();
            }
            try {
                return Optional.of(save(job));
            } catch (DataIntegrityViolationException conflict) {
                if (job.retriedFromJobId() != null) {
                    // 재시도 링크의 부분 유니크 인덱스가 막은 것이다. 미리 보는 검사는 동시에 온 여덟을
                    // 모두 통과시키고, 그때마다 모델을 한 번 더 부른다 -- 판정은 DB가 한다.
                    throw new InterpretationJobNotRetryableException(job.retriedFromJobId(), conflict);
                }
                // 앱이 붙인 id의 말이 이미 있다((user_id, client_message_id) 유니크). 재시도는 옮겨 담은 말의 id를 떼므로
                // 이 갈래는 사용자가 보낸 새 말뿐이다. 이 트랜잭션은 이미 깨졌으니 되돌린 뒤 부르는 쪽이 먼저 들어간 요청을 찾는다.
                UUID clientMessageId = job.messages().stream()
                        .map(InterpretationMessage::clientMessageId)
                        .filter(Objects::nonNull)
                        .findFirst()
                        .orElseThrow(() -> conflict);
                throw new DuplicateInterpretationMessageException(clientMessageId, conflict);
            }
        });
    }

    /**
     * 횟수 한도와 <b>같은 잠금</b> 안에서 센다. 잠금이 다르면 두 요청이 서로의 예약을 못 보고 함께 통과한다.
     *
     * <p>처음 본 글·묶음인지는 <b>저장하기 전에 본다</b>({@link #alreadyQueued}). {@link #saveIfAbsent}처럼 유니크 위반을 잡아 넘기면 이 트랜잭션이
     * 이미 깨진 채 커밋을 시도한다. 같은 메시지의 잡은 같은 사람의 것이라 이 잠금이 두 요청을 줄 세우므로, 먼저 보는
     * 검사가 여기서는 경합 없이 맞다. 그래도 걸리면 인덱스가 막는다.
     */
    @Override
    public Optional<InterpretationJob> saveReceivedIfWithinBudget(
            InterpretationJob job, Instant startsAt, Instant resetsAt, AiCostBudget budget) {
        return transactions.execute(status -> {
            jobs.lockQuota(QUOTA_LOCK_NAMESPACE, job.userId().hashCode());
            if (alreadyQueued(job)) {
                return Optional.empty();
            }
            if (!withinBudget(job.userId(), startsAt, resetsAt, budget)) {
                return Optional.empty();
            }
            return Optional.of(save(job));
        });
    }

    /**
     * 같은 방 글이나 같은 묶음(× 연동)으로 만든 요청이 이미 있는지. 두 유니크 인덱스와 같은 판정을 먼저 본다 — 걸린 뒤에 잡으면 이
     * 트랜잭션이 이미 깨져 있다.
     */
    private boolean alreadyQueued(InterpretationJob job) {
        RoomOrigin room = job.roomOrigin();
        if (room == null) {
            return false;
        }
        if (room.bundled() && jobs.existsBySourceBundleIdAndSourceConnectionId(room.bundleId(), room.connectionId())) {
            return true;
        }
        List<UUID> received = job.messages().stream()
                .map(InterpretationMessage::post)
                .filter(Objects::nonNull)
                .map(RoomPost::receivedMessageId)
                .toList();
        return !received.isEmpty() && messages.existsBySourceMessageIdIn(received);
    }

    /**
     * 이번 달 쓴 비용(사용자가 보낸 요청과 메신저를 합친 것) + 아직 모델을 부르지 않은 잡마다 최악 비용 + 이번 잡의 최악
     * 비용이 한도 안인지. 사용자 요청의 대기도 자리를 잡는다 — 그 요청은 막지 않으므로 먼저 셈에 넣어 둔다.
     */
    private boolean withinBudget(UUID userId, Instant startsAt, Instant resetsAt, AiCostBudget budget) {
        if (!budget.enforced()) {
            return true;
        }
        BigDecimal spent = jobs.sumAiCostUsd(
                userId,
                startsAt.atOffset(ZoneOffset.UTC),
                resetsAt.atOffset(ZoneOffset.UTC),
                budget.unreportedInputUsdPerToken(),
                budget.unreportedOutputUsdPerToken());
        return budget.admits(spent, jobs.countAwaitingModel(userId));
    }

    @Override
    public long countChargedWithin(UUID userId, Instant startsAt, Instant resetsAt) {
        return jobs.countCharged(userId, startsAt.atOffset(ZoneOffset.UTC), resetsAt.atOffset(ZoneOffset.UTC));
    }

    @Override
    public List<InterpretationJob> findHeldPage(UUID userId, UUID afterId, int limit) {
        return toDomain(jobs.findHeldPage(userId, afterId, PageRequest.ofSize(limit)));
    }

    @Override
    public long countHeld(UUID userId) {
        return jobs.countHeld(userId);
    }

    @Override
    public List<UUID> findUserIdsWithHeldJobs(int limit) {
        return jobs.findUserIdsWithHeldJobs(PageRequest.ofSize(limit));
    }

    @Override
    public void deleteById(UUID id) {
        jobs.deleteById(id);
    }

    @Override
    public Optional<InterpretationJob> findById(UUID id) {
        return jobs.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId) {
        return jobs.findByIdAndUserId(id, userId).map(this::toDomain);
    }

    @Override
    public boolean claim(UUID id, Instant startedAt) {
        return jobs.claim(id, atUtc(startedAt)) == 1;
    }

    @Override
    public boolean release(UUID id, String lastError) {
        return jobs.release(id, lastError) == 1;
    }

    /** 고친 행 수를 그대로 답으로 쓴다. 0이면 이 잡은 이미 다른 곳에서 끝나 있었다. */
    @Override
    public boolean finishDone(UUID id, UUID interpretationId, Instant finishedAt) {
        return jobs.finish(id, InterpretationJobStatus.DONE.name(), interpretationId, null, null, atUtc(finishedAt))
                == 1;
    }

    @Override
    public boolean finishNoSchedule(UUID id, InterpretationFailureReason reason, Instant finishedAt) {
        return jobs.finish(
                        id,
                        InterpretationJobStatus.NO_SCHEDULE.name(),
                        null,
                        null,
                        reason == null ? null : reason.name(),
                        atUtc(finishedAt))
                == 1;
    }

    @Override
    public boolean finishFailed(UUID id, InterpretationFailureReason reason, String lastError, Instant finishedAt) {
        return jobs.finish(
                        id,
                        InterpretationJobStatus.FAILED.name(),
                        null,
                        lastError,
                        reason == null ? null : reason.name(),
                        atUtc(finishedAt))
                == 1;
    }

    @Override
    public Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(
            UUID userId, Collection<UUID> interpretationIds) {
        if (interpretationIds.isEmpty()) {
            return Optional.empty();
        }
        return jobs.findByUserIdAndInterpretationIdIn(userId, interpretationIds).stream()
                .findFirst()
                .map(this::toDomain);
    }

    /**
     * 대화 턴을 가르는 조건은 {@link InterpretationJob#shownInConversation}을 SQL로 옮긴 것이다 — 대화 화면의 출처에 공유하기를 더한
     * 목록({@link InterpretationSource#userSubmittedValues})이다. 출처 목록은 도메인이 준다. 말은 페이지의
     * 잡 id 묶음 하나로 한 번에 읽는다.
     */
    /** 차단 사이가 없으면 {@code NOT IN}이 빈 목록이 되지 않게 아무도 아닌 id 하나를 넣는다. */
    @Override
    public List<InterpretationJob> findTeamRoomPage(
            Collection<UUID> teamIds, Collection<UUID> hiddenOwners, Instant since, UUID afterId, int limit) {
        if (teamIds.isEmpty()) {
            return List.of();
        }
        Collection<UUID> hidden = hiddenOwners.isEmpty() ? List.of(NOBODY) : hiddenOwners;
        return toDomain(jobs.findTeamRoomPage(teamIds, hidden, atUtc(since), afterId, PageRequest.ofSize(limit)));
    }

    private static final UUID NOBODY = new UUID(0L, 0L);

    @Override
    public List<InterpretationJob> findConversationPage(UUID userId, Instant since, UUID afterId, int limit) {
        return toDomain(jobs.findConversationPage(
                userId, atUtc(since), InterpretationSource.userSubmittedValues(), afterId, PageRequest.ofSize(limit)));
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
        return toDomain(jobs.findHistoryPage(
                userId, directSources, statusForOthers.name(), afterId, PageRequest.ofSize(limit)));
    }

    @Override
    public Set<UUID> findAlreadyRetried(UUID userId, Collection<UUID> jobIds) {
        if (jobIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jobs.findAlreadyRetried(userId, jobIds));
    }

    @Override
    public boolean recordContinueAfter(UUID id, Instant continueAfter) {
        return jobs.recordContinueAfter(id, atUtc(continueAfter)) == 1;
    }

    @Override
    public boolean hasContinuation(UUID requestId) {
        return jobs.existsContinuation(requestId);
    }

    @Override
    public Set<UUID> findContinued(UUID userId, Collection<UUID> jobIds) {
        if (jobIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jobs.findContinued(userId, jobIds));
    }

    @Override
    public List<UUID> findStalePending(Instant queuedBefore, int limit) {
        return jobs.findStalePending(atUtc(queuedBefore), PageRequest.ofSize(limit));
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
        List<InterpretationJob> failing = toDomain(found);
        jobs.failAll(failing.stream().map(InterpretationJob::id).toList(), reason.name(), lastError, atUtc(finishedAt));
        return failing;
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
