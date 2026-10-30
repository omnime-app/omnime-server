package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.publish.AppliedChange;
import com.jaeychoi.omnime.domain.roster.publish.PublishRoster;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap.ClosedReason;
import com.jaeychoi.omnime.domain.roster.swap.SwapGuard.Board;

import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기 요청에 답한다 — 상대의 수락·거절, 취소, 모임장의 승인·거절(근무 바꾸기 서버 설계 1·3·4절).
 *
 * <ul>
 *   <li>수락 — 상대. PENDING_ACCEPT → PENDING_APPROVAL(모임장 승인), 승인이 없으면 바로 APPLIED.
 *   <li>거절 — 상대. PENDING_ACCEPT → DECLINED.
 *   <li>취소 — 요청한 사람(승인 전까지), 상대(수락한 뒤 승인 전까지). PENDING_* → CANCELLED.
 *   <li>승인 — 모임장. PENDING_APPROVAL → APPLIED.
 *   <li>거절 — 모임장. PENDING_APPROVAL → REJECTED.
 * </ul>
 *
 * <p><b>모든 상태 바꾸기는 근무표 행을 잠근 뒤</b> 요청을 다시 읽고 조건부로 쓴다(상태가 그대로일 때만) — 두 번 수락·늦은 승인이 이기지 못한다.
 * 이 단계가 아니면 409 {@code ROSTER_SWAP_NOT_ALLOWED}(지금 상태와 함께).
 *
 * <p><b>수락·승인은 서버가 다시 본다</b> — 마감이 지났으면 EXPIRED, 두 사람 중 하나가 근무표에서 빠졌거나 모임을 떠났거나 둘이 차단 관계가 됐거나
 * 걸린 칸이 게시본과 다르면 STALE로 닫는다(닫힘은 남기고 409). 바꾼 뒤 반드시 지킬 조건을 어기면 멤버의 수락은 막고(409 {@code
 * ROSTER_SWAP_BREAKS_CONDITIONS} + 목록), 모임장의 승인은 {@code forced}를 함께 보낼 때만 된다(Q3) — 그때 들어오는 칸에 "조건 어김" 표시가
 * 남는다. 조건을 어기지 않으면 {@code forced}는 보지 않는다.
 *
 * <p>모임장 승인은 요청을 만들 때의 근무표 설정을 따른다(W2). 모임장이 두 사람 중 하나면 승인을 건너뛴다 — 이미 동의했다(Q7).
 *
 * <p>반영은 게시 길을 탄다({@link PublishRoster#applyChange}) — 게시본에 바뀐 칸만 얹은 새 revision, 두 사람 캘린더만 바뀐다.
 */
@RequiredArgsConstructor
public class AnswerRosterSwap {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTeams teams;
    private final CheckRoster check;
    private final RosterSwaps swaps;
    private final RosterBlocks blocks;
    private final PublishRoster publish;
    private final RosterSwapEvents events;
    private final Clock clock;

    /**
     * @throws RosterSwapNotFoundException 요청한 사람·상대·모임장이 아니다(404)
     * @throws RosterSwapStateException 상대가 아니거나 수락을 기다리지 않는다({@code NOT_ALLOWED}), 마감이 지나 닫았다({@code EXPIRED}),
     *     근무표가 바뀌어 닫았다({@code STALE})
     * @throws RosterSwapBreaksConditionsException 바꾼 뒤 반드시 지킬 조건을 어긴다
     */
    public RosterSwap accept(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (!userId.equals(seen.swap().targetId())) {
            throw notAllowed(seen.swap());
        }
        return answer(seen, SwapStatus.PENDING_ACCEPT, (locked, current) -> {
            Instant now = clock.instant();
            Board board = SwapGuard.board(locked, check);
            Optional<Outcome> closed = closeIfDead(board, current, seen.team(), now);
            if (closed.isPresent()) {
                return closed.get();
            }
            List<ConditionViolation> breaks = board.evaluate(current.change());
            if (!breaks.isEmpty()) {
                return new Outcome(current, new RosterSwapBreaksConditionsException(breaks));
            }
            boolean approval = current.ownerApproval()
                    && !seen.team().isOwner(current.requesterId())
                    && !seen.team().isOwner(current.targetId());
            if (approval) {
                RosterSwap next = current.accepted(SwapStatus.PENDING_APPROVAL, now);
                write(next, current.status());
                events.awaitingApproval(board.roster(), next);
                return new Outcome(next, null);
            }
            RosterSwap accepted = current.accepted(SwapStatus.APPLIED, now);
            return new Outcome(apply(locked, board, accepted, current.status(), current.change(), userId, now), null);
        });
    }

    /** @throws RosterSwapStateException 상대가 아니거나 수락을 기다리지 않는다({@code NOT_ALLOWED}) */
    public RosterSwap decline(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (!userId.equals(seen.swap().targetId())) {
            throw notAllowed(seen.swap());
        }
        return close(seen, userId, SwapStatus.DECLINED, current -> current.status() == SwapStatus.PENDING_ACCEPT);
    }

    /**
     * 요청한 사람은 수락 전·후(승인 전까지), 상대는 수락한 뒤(승인 전까지) 취소한다 — 수락 전의 상대는 거절한다(화면 5절).
     *
     * @throws RosterSwapStateException 지금 이 사람이 취소할 수 없다({@code NOT_ALLOWED})
     */
    public RosterSwap cancel(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (!seen.swap().involves(userId)) {
            throw notAllowed(seen.swap());
        }
        return close(
                seen,
                userId,
                SwapStatus.CANCELLED,
                current -> current.requesterId().equals(userId)
                        ? current.status().open()
                        : current.status() == SwapStatus.PENDING_APPROVAL);
    }

    /**
     * @param forced 조건을 어기는 것을 알고 승인한다(Q3). 어기지 않으면 보지 않는다
     * @throws RosterSwapStateException 승인을 기다리지 않는다({@code NOT_ALLOWED}), 마감이 지나 닫았다({@code EXPIRED}), 근무표가 바뀌어
     *     닫았다({@code STALE})
     * @throws RosterSwapBreaksConditionsException 조건을 어기는데 {@code forced}가 아니다
     */
    public RosterSwap approve(UUID ownerId, UUID swapId, boolean forced) {
        Seen seen = visible(ownerId, swapId);
        gate.writable(ownerId, seen.roster().id());
        return answer(seen, SwapStatus.PENDING_APPROVAL, (locked, current) -> {
            Instant now = clock.instant();
            Board board = SwapGuard.board(locked, check);
            Optional<Outcome> closed = closeIfDead(board, current, seen.team(), now);
            if (closed.isPresent()) {
                return closed.get();
            }
            CellChange change = current.change();
            List<ConditionViolation> breaks = board.evaluate(change);
            if (!breaks.isEmpty() && !forced) {
                return new Outcome(current, new RosterSwapBreaksConditionsException(breaks));
            }
            boolean force = !breaks.isEmpty();
            RosterSwap decided = current.decided(SwapStatus.APPLIED, ownerId, force, now);
            return new Outcome(
                    apply(locked, board, decided, current.status(), force ? change.forced() : change, ownerId, now),
                    null);
        });
    }

    /** @throws RosterSwapStateException 승인을 기다리지 않는다({@code NOT_ALLOWED}) */
    public RosterSwap reject(UUID ownerId, UUID swapId) {
        Seen seen = visible(ownerId, swapId);
        gate.writable(ownerId, seen.roster().id());
        return answer(seen, SwapStatus.PENDING_APPROVAL, (locked, current) -> {
            RosterSwap next = current.decided(SwapStatus.REJECTED, ownerId, false, clock.instant());
            write(next, current.status());
            events.closed(seen.roster(), next, ownerId);
            return new Outcome(next, null);
        });
    }

    /** 요청한 사람·상대·지금 모임장만 본다. 그 밖은 없는 것과 같다. */
    private Seen visible(UUID userId, UUID swapId) {
        RosterSwap swap = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        Roster roster = rosters.find(swap.rosterId()).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        RosterTeam team = teams.requireMember(userId, roster.teamId());
        if (!swap.involves(userId) && !team.isOwner(userId)) {
            throw new RosterSwapNotFoundException(swapId);
        }
        return new Seen(swap, roster, team);
    }

    private record Seen(RosterSwap swap, Roster roster, RosterTeam team) {}

    /** @param error 커밋한 뒤 던질 것 — 닫은 것은 남아야 해서 잠금 밖에서 던진다. 없으면 비어 있다 */
    private record Outcome(RosterSwap swap, RuntimeException error) {}

    @FunctionalInterface
    private interface Step {
        Outcome run(LockedRoster locked, RosterSwap current);
    }

    /** 근무표를 잠그고 요청을 다시 읽어, {@code expected} 상태일 때만 {@code step}을 한다. */
    private RosterSwap answer(Seen seen, SwapStatus expected, Step step) {
        UUID swapId = seen.swap().id();
        Outcome outcome = rosters.locked(seen.roster().id(), locked -> {
                    RosterSwap current = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
                    if (current.status() != expected) {
                        return new Outcome(current, notAllowed(current));
                    }
                    return step.run(locked, current);
                })
                .orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        if (outcome.error() != null) {
            throw outcome.error();
        }
        return outcome.swap();
    }

    private RosterSwap close(Seen seen, UUID by, SwapStatus next, Predicate<RosterSwap> allowed) {
        UUID swapId = seen.swap().id();
        Outcome outcome = rosters.locked(seen.roster().id(), locked -> {
                    RosterSwap current = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
                    if (!allowed.test(current)) {
                        return new Outcome(current, notAllowed(current));
                    }
                    RosterSwap closed = current.closed(next, null, clock.instant());
                    write(closed, current.status());
                    events.closed(seen.roster(), closed, by);
                    return new Outcome(closed, null);
                })
                .orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        if (outcome.error() != null) {
            throw outcome.error();
        }
        return outcome.swap();
    }

    /** 마감이 지났으면 EXPIRED, 더는 맞지 않으면 STALE로 닫는다 — 닫힘은 남기고 409를 던질 결과. */
    private Optional<Outcome> closeIfDead(Board board, RosterSwap current, RosterTeam team, Instant now) {
        if (!now.isBefore(current.deadline())) {
            RosterSwap expired = current.closed(SwapStatus.EXPIRED, null, now);
            write(expired, current.status());
            events.closed(board.roster(), expired, null);
            return Optional.of(new Outcome(
                    expired,
                    new RosterSwapStateException(
                            expired.id(), expired.status(), RosterSwapStateException.Reason.EXPIRED)));
        }
        Optional<ClosedReason> stale = SwapGuard.staleReason(board, current, team, blocks);
        if (stale.isEmpty()) {
            return Optional.empty();
        }
        RosterSwap closed = current.closed(SwapStatus.STALE, stale.get(), now);
        write(closed, current.status());
        events.closed(board.roster(), closed, null);
        return Optional.of(new Outcome(
                closed,
                new RosterSwapStateException(closed.id(), closed.status(), RosterSwapStateException.Reason.STALE)));
    }

    /** 게시본에 얹고(게시 길) 반영됨으로 적는다. */
    private RosterSwap apply(
            LockedRoster locked,
            Board board,
            RosterSwap base,
            SwapStatus expected,
            CellChange change,
            UUID actor,
            Instant now) {
        AppliedChange applied = publish.applyChange(locked, change, base.id(), actor, now);
        RosterSwap next = base.applied(applied.revision(), applied.draftKept(), now);
        write(next, expected);
        events.applied(board.roster(), next);
        return next;
    }

    /** 잠금 안에서는 상태가 그대로여야 한다 — 아니면 되돌린다. */
    private void write(RosterSwap next, SwapStatus expected) {
        if (!swaps.replace(next, expected)) {
            throw new IllegalStateException("roster swap " + next.id() + " changed under the roster lock");
        }
    }

    private static RosterSwapStateException notAllowed(RosterSwap swap) {
        return new RosterSwapStateException(swap.id(), swap.status(), RosterSwapStateException.Reason.NOT_ALLOWED);
    }
}
