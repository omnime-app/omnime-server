package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 해석 잡의 진실. Redis가 통째로 사라져도 여기 남은 {@code status}만으로 전부 복구된다. */
public interface InterpretationJobRepository {

    InterpretationJob save(InterpretationJob job);

    /**
     * 이미 같은 원본 메시지로 만들어진 잡이 있으면 아무것도 하지 않고 빈 값을 돌려준다. 판정은
     * 애플리케이션 검사가 아니라 {@code source_message_id} 유니크 인덱스가 한다.
     */
    Optional<InterpretationJob> saveIfAbsent(InterpretationJob job);

    Optional<InterpretationJob> findById(UUID id);

    /** 소유자까지 함께 확인한다. 다른 사용자의 잡이면 빈 값이다. */
    Optional<InterpretationJob> findByIdAndUserId(UUID id, UUID userId);

    /**
     * {@code PENDING}인 잡 하나를 {@code RUNNING}으로 원자적으로 옮기고 시도 횟수를 올린다.
     *
     * <p>가져가지 못했으면 {@code false}다 — 큐가 같은 잡을 두 번 줬거나 워커가 여러 대라는 뜻이고,
     * 둘 다 정상이다. <b>워커를 별도 프로세스로 떼어내도 되는 근거가 이 한 줄이다.</b>
     */
    boolean claim(UUID id, Instant startedAt);

    /** 실패한 {@code RUNNING} 잡을 다시 {@code PENDING}으로 되돌린다. 이미 끝났으면 {@code false}. */
    boolean release(UUID id, String lastError);

    void finishDone(UUID id, UUID interpretationId, Instant finishedAt);

    void finishNoSchedule(UUID id, Instant finishedAt);

    void finishFailed(UUID id, String lastError, Instant finishedAt);

    /**
     * 출처가 주어진 값 중 하나인 잡을 최신순으로. 기록이 "사용자가 직접 넣은 것"을 고를 때 쓴다.
     *
     * <p>출처를 목록으로 받는 이유는 직접 입력의 출처가 모달리티마다 다른 값이기 때문이다
     * ({@code text} {@code image}). 무엇이 직접 입력인지는 도메인이 정하고 여기는 받은 값만 본다.
     */
    List<InterpretationJob> findByUserIdAndInputSourceIn(UUID userId, Collection<String> inputSources, int limit);

    /**
     * 출처가 주어진 값 중 어느 것도 아니면서 그 상태인 잡을 최신순으로. 기록이 "메신저에서 자동으로
     * 읽었고 일정을 찾은 것"을 고를 때 쓴다.
     *
     * <p>제공자 키를 나열하지 않고 부정으로 거르는 이유는 제공자가 서버 데이터라 열거할 수 없기
     * 때문이다 — 열거할 수 있는 쪽은 직접 입력뿐이다.
     */
    List<InterpretationJob> findByUserIdAndInputSourceNotInAndStatus(
            UUID userId, Collection<String> inputSources, InterpretationJobStatus status, int limit);

    /**
     * 그 해석들 중 하나를 결과로 가리키는 잡. 확정된 일정이 어느 메시지에서 나왔는지 되짚을 때 쓴다.
     *
     * <p>id를 목록으로 받는 이유는 {@code interpretation_id}가 묶음의 첫 제안만 가리키기 때문이다.
     * 사진 한 장에서 나온 다섯 건 중 셋째를 수락해도 같은 잡에 닿아야 한다.
     */
    Optional<InterpretationJob> findByUserIdAndInterpretationIdIn(UUID userId, Collection<UUID> interpretationIds);

    /** 큐에서 유실된 것으로 보이는 {@code PENDING} 잡. */
    List<UUID> findStalePending(Instant createdBefore, int limit);

    /** 워커가 죽은 것으로 보이는 {@code RUNNING} 잡. */
    List<UUID> findStaleRunning(Instant startedBefore, int limit);

    /** 재시도 한도를 넘긴 잡을 {@code FAILED}로 고정한다. 고정된 잡 수를 돌려준다. */
    int failExhausted(int maxAttempts, Instant finishedAt);
}
