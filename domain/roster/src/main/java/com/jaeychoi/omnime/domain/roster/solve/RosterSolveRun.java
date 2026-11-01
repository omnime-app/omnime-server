package com.jaeychoi.omnime.domain.roster.solve;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 계산 한 번(설계 2절 roster_solve_run). <b>QUEUED 줄이 곧 아웃박스다</b> — 근무표를 바꾸는 트랜잭션과 같은 커밋에 들어가므로 "계산 중인데
 * 잡이 없다"가 생기지 않는다. 큐에는 id만 실린다.
 *
 * @param inputHash 문제의 지문 — 같은 지문·같은 seed면 다시 풀지 않고 앞 결과를 쓴다. 풀기 전에는 비어 있다
 * @param draftVersion 빈 칸만 채우기가 계산한 다듬기의 번호({@link com.jaeychoi.omnime.domain.roster.Roster#draftVersion}) — 적용할 때
 *     그사이 다듬기가 바뀌었는지 본다. 다른 종류면 비어 있다
 * @param conflict 답이 없음을 증명했을 때 부딪힌 조건
 * @param shortages 신청 때문에 생긴 부족(SHORTAGE)
 * @param feasible WHAT_IF의 답. 시간 안에 못 가렸으면 비어 있다
 * @param failure 실패했을 때 화면에 보일 말
 * @param attempts 워커가 집은 횟수 — 죽은 워커에서 되살린 것까지
 * @param leaseUntil RUNNING이 살아 있다고 믿는 때. 풀이기가 도는 동안 늘린다 — 지나면 스윕이 되살린다
 */
public record RosterSolveRun(
        UUID id,
        UUID rosterId,
        SolveKind kind,
        RunStatus status,
        SolveOutcome outcome,
        SolveOptions options,
        RunTrigger trigger,
        UUID requestedBy,
        String inputHash,
        Integer draftVersion,
        SolveConflict conflict,
        List<SlotShortage> shortages,
        Boolean feasible,
        Long elapsedMs,
        String failure,
        int attempts,
        Instant leaseUntil,
        Instant createdAt,
        Instant queuedAt,
        Instant startedAt,
        Instant finishedAt) {

    public RosterSolveRun {
        shortages = shortages == null ? List.of() : List.copyOf(shortages);
    }

    /** 같은 계산에 부족 칸을 붙인 것 — 저장소가 부족 칸을 따로 읽어 붙인다. */
    public RosterSolveRun withShortages(List<SlotShortage> found) {
        return new RosterSolveRun(
                id,
                rosterId,
                kind,
                status,
                outcome,
                options,
                trigger,
                requestedBy,
                inputHash,
                draftVersion,
                conflict,
                found,
                feasible,
                elapsedMs,
                failure,
                attempts,
                leaseUntil,
                createdAt,
                queuedAt,
                startedAt,
                finishedAt);
    }

    public static RosterSolveRun queued(
            UUID rosterId,
            SolveKind kind,
            SolveOptions options,
            RunTrigger trigger,
            UUID requestedBy,
            Integer draftVersion,
            Instant now) {
        return new RosterSolveRun(
                UuidV7.generate(),
                rosterId,
                kind,
                RunStatus.QUEUED,
                null,
                options,
                trigger,
                requestedBy,
                null,
                draftVersion,
                null,
                List.of(),
                null,
                null,
                null,
                0,
                null,
                now,
                now,
                null,
                null);
    }

    /** 신청 때문에 생긴 부족 — 풀이기를 돌리지 않고 끝난 계산(화면 4-1 ②). */
    public static RosterSolveRun shortage(
            UUID rosterId,
            SolveOptions options,
            RunTrigger trigger,
            UUID requestedBy,
            List<SlotShortage> shortages,
            Instant now) {
        return new RosterSolveRun(
                UuidV7.generate(),
                rosterId,
                SolveKind.FULL,
                RunStatus.DONE,
                SolveOutcome.SHORTAGE,
                options,
                trigger,
                requestedBy,
                null,
                null,
                null,
                shortages,
                null,
                0L,
                null,
                0,
                null,
                now,
                now,
                now,
                now);
    }

    /** 끝난 계산 — 결과를 싣는다. */
    public RosterSolveRun done(
            SolveOutcome result,
            String hash,
            SolveConflict foundConflict,
            List<SlotShortage> foundShortages,
            Boolean answer,
            long elapsed,
            Instant now) {
        return new RosterSolveRun(
                id,
                rosterId,
                kind,
                RunStatus.DONE,
                result,
                options,
                trigger,
                requestedBy,
                hash,
                draftVersion,
                foundConflict,
                foundShortages,
                answer,
                elapsed,
                null,
                attempts,
                null,
                createdAt,
                queuedAt,
                startedAt,
                now);
    }
}
