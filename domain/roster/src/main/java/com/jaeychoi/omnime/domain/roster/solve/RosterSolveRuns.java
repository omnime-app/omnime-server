package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;

/**
 * 계산과 대안의 저장소. 상태를 바꾸는 쓰기는 모두 <b>조건부</b>다 — 지금 상태가 맞을 때만 바뀌고, 바뀌었는지를 돌려준다. 워커가 여러 대여도,
 * 늦게 끝난 옛 계산이 있어도 그것으로 하나만 이긴다.
 */
public interface RosterSolveRuns {

    void insert(RosterSolveRun run);

    Optional<RosterSolveRun> find(UUID runId);

    /** 근무표의 가장 최근 계산 — 그 종류 중에서. 카드는 대안 다섯(FULL)만 본다. */
    Optional<RosterSolveRun> latest(UUID rosterId, Set<SolveKind> kinds);

    /** 대기·실행 중인 계산(종류 무관). */
    List<RosterSolveRun> active(UUID rosterId);

    /** 이 근무표에 계산이 하나라도 있었나 — 신청 마감이 두 번 계산을 만들지 않게. */
    boolean any(UUID rosterId);

    /**
     * 대기·실행 중인 계산을 CANCELLED로 — 새 계산이 앞 계산을 덮는다(설계 "취소·덮어쓰기"). 도는 워커는 풀이기의 확인에서 이것을 보고 멈춘다.
     *
     * @return 취소한 수
     */
    int cancelActive(UUID rosterId, Instant now);

    /** 대기 중인 계산을 집는다 — QUEUED일 때만 RUNNING으로 바꾸고 임차를 적는다. 진 쪽은 비어 있다. */
    Optional<RosterSolveRun> claim(UUID runId, Instant leaseUntil, Instant now);

    /** RUNNING일 때만 임차를 늘린다. @return 아직 RUNNING이면 참 — 거짓이면 취소·덮어쓰기됐다 */
    boolean extendLease(UUID runId, Instant leaseUntil);

    /** RUNNING일 때만 끝난 것으로 적는다(결과·지문·걸린 시간). */
    boolean finish(RosterSolveRun done);

    /** 대기·실행 중일 때만 실패로 적는다. */
    boolean fail(UUID runId, String failure, Instant now);

    /** RUNNING일 때만 CANCELLED로 — 늦게 끝난 옛 계산. */
    boolean cancel(UUID runId, Instant now);

    /**
     * 같은 근무표·종류·지문·seed로 끝난 계산 — 다시 풀지 않고 결과를 옮긴다(설계 5절). 게시가 고르지 않은 대안을 지운 계산은 나오지 않는다 —
     * 옮기면 대안이 모자란다.
     */
    Optional<RosterSolveRun> reusable(UUID rosterId, SolveKind kind, String inputHash, int seedOffset, UUID except);

    void insertCandidates(List<RosterCandidate> candidates);

    /** 계산의 대안, 차례대로. */
    List<RosterCandidate> candidates(UUID runId);

    Optional<RosterCandidate> candidate(UUID candidateId);

    void markChosen(UUID candidateId, Instant now);

    void markApplied(UUID candidateId, List<RosterAssignment> previous, String appliedHash, Instant now);

    /** 적용했고 아직 되돌리지 않았을 때만. @return 되돌렸다고 적었으면 참 */
    boolean markUndone(UUID candidateId, Instant now);

    /** {@code queuedBefore}보다 앞에 실린 채 아직 대기인 계산 — 커밋 뒤 내보내기가 사라졌을 수 있다. */
    List<UUID> staleQueued(Instant queuedBefore, int limit);

    /** 대기일 때만 실은 때를 지금으로. @return 바꿨으면 참 — 그때만 다시 싣는다 */
    boolean touchQueued(UUID runId, Instant now);

    /** 임차가 지난 RUNNING — 그 워커는 죽었다. */
    List<RosterSolveRun> expiredRunning(Instant now, int limit);

    /** 임차가 지난 RUNNING일 때만 QUEUED로 되돌린다. */
    boolean requeue(UUID runId, Instant now);
}
