package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMember;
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
 *
 * <p><b>대신할 사람 찾기</b>(근무 바꾸기 서버 설계 5절) — 맡은 사람이 생기기 전에는 물은 사람이 답한다.
 *
 * <ul>
 *   <li>"맡을게요"({@link #accept}) — 근무표를 잠근 뒤 요청이 아직 PENDING_ACCEPT이고 맡은 사람이 없을 때만 조건부 쓰기로 상대를 채운다 —
 *       동시에 눌러도 한 사람만. 그 사람으로 바꾼 뒤 모양을 다시 센다(물을 때와 달라졌을 수 있다). 늦게 누른 사람은 409 {@code
 *       ROSTER_SWAP_TAKEN}. 맡으면 넘기기를 수락한 것과 같다 — 모임장 승인, 또는 바로 반영.
 *   <li>"어려워요"({@link #decline}) — 답을 적는다. 지금도 맡을 수 있는 물은 사람이 모두 어렵다고 하면 DECLINED로 닫는다.
 *   <li>모임장에게 알리기({@link #alertOwner}) — 아무도 맡지 않고 닫혔을 때(DECLINED·EXPIRED) 요청한 사람이 한 번.
 * </ul>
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
     * 상대의 수락. 대신할 사람 찾기는 물은 사람의 "맡을게요"다({@link #take}).
     *
     * @throws RosterSwapNotFoundException 요청한 사람·상대·모임장·물은 사람이 아니다(404)
     * @throws RosterSwapStateException 상대가 아니거나 수락을 기다리지 않는다({@code NOT_ALLOWED}), 마감이 지나 닫았다({@code EXPIRED}),
     *     근무표가 바뀌어 닫았다({@code STALE}), 다른 물은 사람이 먼저 맡았다({@code TAKEN}), 물은 사람이 지금은 맡을 수 없다({@code
     *     CANNOT_TAKE})
     * @throws RosterSwapBreaksConditionsException 바꾼 뒤 반드시 지킬 조건을 어긴다
     */
    public RosterSwap accept(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (answersAsInvitee(seen.swap(), userId)) {
            return take(seen, userId);
        }
        if (!userId.equals(seen.swap().targetId())) {
            throw notAllowed(seen.swap());
        }
        return answer(seen, userId, false, SwapStatus.PENDING_ACCEPT, (locked, current, team) -> {
            Instant now = clock.instant();
            Board board = SwapGuard.board(locked, check);
            Optional<Outcome> closed = closeIfDead(board, current, team, now);
            if (closed.isPresent()) {
                return closed.get();
            }
            List<ConditionViolation> breaks = board.evaluate(current.change(board.published()));
            if (!breaks.isEmpty()) {
                return new Outcome(
                        current,
                        new RosterSwapBreaksConditionsException(
                                breaks, board.published().accounts()));
            }
            return accepted(locked, board, team, current, current.status(), userId, now);
        });
    }

    /**
     * 상대가 수락했다(대신할 사람 찾기는 맡았다) — 모임장 승인이면 PENDING_APPROVAL, 아니면 바로 반영. 모임장이 두 사람 중 하나면 승인을 건너뛴다(Q7).
     */
    private Outcome accepted(
            LockedRoster locked,
            Board board,
            RosterTeam team,
            RosterSwap current,
            SwapStatus expected,
            UUID userId,
            Instant now) {
        boolean approval =
                current.ownerApproval() && !team.isOwner(current.requesterId()) && !team.isOwner(current.targetId());
        if (approval) {
            RosterSwap next = current.accepted(SwapStatus.PENDING_APPROVAL, now);
            write(next, expected);
            events.awaitingApproval(board.roster(), next);
            return new Outcome(next, null);
        }
        RosterSwap accepted = current.accepted(SwapStatus.APPLIED, now);
        return new Outcome(
                apply(locked, board, accepted, expected, current.change(board.published()), userId, now), null);
    }

    /**
     * 대신할 사람 찾기의 "맡을게요". 근무표를 잠근 뒤 다시 읽어 — 맡은 사람이 이미 있으면 {@code TAKEN}, 수락을 기다리지 않거나 이 사람이 물은
     * 사람이 아니거나 이미 "어려워요"라고 했으면 {@code NOT_ALLOWED}. 마감·요청한 사람 쪽의 STALE은 맞교환·넘기기와 같이 닫는다. 이 사람이 근무표에서
     * 빠졌거나 요청한 사람과 차단 관계가 됐으면 없는 것과 같고(404), 그날 근무가 생겼거나 그 포지션을 할 수 없게 됐거나 "안 돼요"를 냈으면 {@code
     * CANNOT_TAKE}, 맡으면 조건을 어기면 {@code BREAKS_CONDITIONS} — 셋 다 요청은 그대로 열려 있다(다른 물은 사람이 맡을 수 있다).
     */
    private RosterSwap take(Seen seen, UUID userId) {
        UUID swapId = seen.swap().id();
        return run(seen, userId, false, (locked, current, team) -> {
            if (current.targetId() != null) {
                return new Outcome(current, userId.equals(current.targetId()) ? notAllowed(current) : taken(current));
            }
            if (current.status() != SwapStatus.PENDING_ACCEPT) {
                return new Outcome(current, notAllowed(current));
            }
            boolean asked = swaps.invitees(swapId).stream()
                    .anyMatch(invitee -> invitee.userId().equals(userId) && !invitee.declined());
            if (!asked) {
                return new Outcome(current, notAllowed(current));
            }
            Instant now = clock.instant();
            Board board = SwapGuard.board(locked, check);
            Optional<Outcome> closed = closeIfDead(board, current, team, now);
            if (closed.isPresent()) {
                return closed.get();
            }
            if (!SwapGuard.invitable(board, team, blocks, current.requesterId(), userId)) {
                return new Outcome(current, new RosterSwapNotFoundException(swapId));
            }
            SwapCell from = current.fromCell();
            RosterMember taker = board.member(userId).orElseThrow();
            if (board.worksOn(taker.memberId(), from.date())
                    || !taker.canDo(from.positionId())
                    || board.rules().unavailable(taker.memberId(), from.date())) {
                return new Outcome(
                        current,
                        new RosterSwapStateException(
                                swapId, current.status(), RosterSwapStateException.Reason.CANNOT_TAKE));
            }
            RosterSwap mine = current.takenBy(userId, now);
            List<ConditionViolation> breaks = board.evaluate(mine.change(board.published()));
            if (!breaks.isEmpty()) {
                return new Outcome(
                        current,
                        new RosterSwapBreaksConditionsException(
                                breaks, board.published().accounts()));
            }
            if (!swaps.take(swapId, userId, now)) {
                return new Outcome(current, taken(current));
            }
            events.taken(board.roster(), mine);
            return accepted(locked, board, team, mine, current.status(), userId, now);
        });
    }

    /**
     * 상대의 거절 → DECLINED. 대신할 사람 찾기는 물은 사람의 "어려워요"다 — 답을 적고, 지금도 맡을 수 있는 물은 사람이 모두 어렵다고 했으면 DECLINED로
     * 닫는다(근무표에서 빠졌거나 요청한 사람과 차단 관계가 된 물은 사람은 기다리지 않는다).
     *
     * @throws RosterSwapStateException 상대(물은 사람)가 아니거나 수락을 기다리지 않거나 이미 답했다({@code NOT_ALLOWED}), 다른 물은 사람이
     *     먼저 맡았다({@code TAKEN})
     */
    public RosterSwap decline(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (answersAsInvitee(seen.swap(), userId)) {
            return declineInvite(seen, userId);
        }
        if (!userId.equals(seen.swap().targetId())) {
            throw notAllowed(seen.swap());
        }
        return close(seen, userId, SwapStatus.DECLINED, current -> current.status() == SwapStatus.PENDING_ACCEPT);
    }

    private RosterSwap declineInvite(Seen seen, UUID userId) {
        UUID swapId = seen.swap().id();
        return run(seen, userId, false, (locked, current, team) -> {
            if (current.targetId() != null) {
                return new Outcome(current, taken(current));
            }
            Instant now = clock.instant();
            if (current.status() != SwapStatus.PENDING_ACCEPT || !swaps.decline(swapId, userId, now)) {
                return new Outcome(current, notAllowed(current));
            }
            Board board = SwapGuard.board(locked, check);
            boolean waiting = swaps.invitees(swapId).stream()
                    .anyMatch(invitee -> !invitee.declined()
                            && SwapGuard.invitable(board, team, blocks, current.requesterId(), invitee.userId()));
            if (waiting) {
                return new Outcome(current, null);
            }
            RosterSwap closed = current.closed(SwapStatus.DECLINED, null, now);
            write(closed, current.status());
            events.allDeclined(board.roster(), closed);
            return new Outcome(closed, null);
        });
    }

    /**
     * 아무도 맡지 않은 대신할 사람 찾기에서 요청한 사람이 모임장에게 알린다 — 모두 "어려워요"(DECLINED)이거나 마감(EXPIRED)으로 닫힌 뒤, 한 요청에
     * 한 번. 요청한 사람이 모임장이면 알릴 사람이 없다.
     *
     * @throws RosterSwapStateException 요청한 사람이 아니거나, 그런 요청이 아니거나, 이미 알렸다({@code NOT_ALLOWED})
     */
    public RosterSwap alertOwner(UUID userId, UUID swapId) {
        Seen seen = visible(userId, swapId);
        if (!userId.equals(seen.swap().requesterId())) {
            throw notAllowed(seen.swap());
        }
        return run(seen, userId, false, (locked, current, team) -> {
            boolean nobodyTook = current.awaitingTaker()
                    && (current.status() == SwapStatus.DECLINED || current.status() == SwapStatus.EXPIRED);
            Instant now = clock.instant();
            if (!nobodyTook
                    || current.ownerAlertedAt() != null
                    || team.isOwner(current.requesterId())
                    || !swaps.alertOwner(swapId, now)) {
                return new Outcome(current, notAllowed(current));
            }
            RosterSwap alerted = current.ownerAlerted(now);
            events.ownerAlerted(seen.roster(), alerted);
            return new Outcome(alerted, null);
        });
    }

    /** 대신할 사람 찾기의 물은 사람으로 답한다 — 요청한 사람도, 이미 맡은 사람도 아니다. */
    private static boolean answersAsInvitee(RosterSwap swap, UUID userId) {
        return swap.kind() == SwapKind.OPEN_CALL
                && !userId.equals(swap.requesterId())
                && !userId.equals(swap.targetId());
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
                current -> userId.equals(current.requesterId())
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
        return answer(seen, ownerId, true, SwapStatus.PENDING_APPROVAL, (locked, current, team) -> {
            Instant now = clock.instant();
            Board board = SwapGuard.board(locked, check);
            Optional<Outcome> closed = closeIfDead(board, current, team, now);
            if (closed.isPresent()) {
                return closed.get();
            }
            CellChange change = current.change(board.published());
            List<ConditionViolation> breaks = board.evaluate(change);
            if (!breaks.isEmpty() && !forced) {
                return new Outcome(
                        current,
                        new RosterSwapBreaksConditionsException(
                                breaks, board.published().accounts()));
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
        return answer(seen, ownerId, true, SwapStatus.PENDING_APPROVAL, (locked, current, team) -> {
            RosterSwap next = current.decided(SwapStatus.REJECTED, ownerId, false, clock.instant());
            write(next, current.status());
            events.closed(seen.roster(), next, ownerId);
            return new Outcome(next, null);
        });
    }

    /**
     * 요청한 사람·상대·지금 모임장, 그리고 대신할 사람 찾기의 물은 사람만 본다({@link SwapGuard#seatOf}). 모임장이 아니면 <b>지금 그 근무표의 근무할
     * 멤버</b>여야 한다 — 근무표에서 빠진 사람은 자기가 걸렸던 요청도 없는 것과 같다. 그 밖은 없는 것과 같다(404). 맡은 사람이 생긴 뒤의 다른 물은
     * 사람은 409 {@code TAKEN}. 보이는 사람이어도 끝난 모임이면 410이다 — 이 유스케이스는 모두 쓰기다.
     *
     * <p>여기서 본 모임(멤버·모임장)은 잠그기 전의 것이라 판단에 쓰지 않는다 — 잠근 뒤 {@link #run}이 다시 읽는다.
     */
    private Seen visible(UUID userId, UUID swapId) {
        RosterSwap swap = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        Roster roster = rosters.find(swap.rosterId()).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        RosterTeam team = teams.requireMember(userId, roster.teamId());
        requireSeat(swap, userId, team, rosters.rostersWithMember(roster.teamId(), userId));
        gate.activeMember(userId, roster.teamId());
        return new Seen(swap, roster);
    }

    /**
     * 이 사람이 이 요청에 앉을 자리가 있는가 — 없으면 404, 대신할 사람 찾기를 다른 사람이 맡았으면 409 {@code TAKEN}.
     *
     * @param working 이 모임에서 이 사람이 지금 근무할 멤버인 근무표
     */
    private void requireSeat(RosterSwap swap, UUID userId, RosterTeam team, Set<UUID> working) {
        boolean owner = team.isOwner(userId);
        if (!owner && !working.contains(swap.rosterId())) {
            throw new RosterSwapNotFoundException(swap.id());
        }
        List<SwapInvitee> invitees = swap.kind() == SwapKind.OPEN_CALL ? swaps.invitees(swap.id()) : List.of();
        SwapGuard.Seat seat = SwapGuard.seatOf(swap, userId, owner, invitees, blocks)
                .orElseThrow(() -> new RosterSwapNotFoundException(swap.id()));
        if (seat == SwapGuard.Seat.PASSED_OVER) {
            throw taken(swap);
        }
    }

    private record Seen(RosterSwap swap, Roster roster) {}

    /** @param error 커밋한 뒤 던질 것 — 닫은 것은 남아야 해서 잠금 밖에서 던진다. 없으면 비어 있다 */
    private record Outcome(RosterSwap swap, RuntimeException error) {}

    /** 잠근 뒤의 한 걸음. {@code team}은 잠근 뒤 다시 읽은 모임이다. */
    @FunctionalInterface
    private interface Step {
        Outcome run(LockedRoster locked, RosterSwap current, RosterTeam team);
    }

    /** 근무표를 잠그고 요청을 다시 읽어, {@code expected} 상태일 때만 {@code step}을 한다. */
    private RosterSwap answer(Seen seen, UUID userId, boolean asOwner, SwapStatus expected, Step step) {
        return run(
                seen,
                userId,
                asOwner,
                (locked, current, team) -> current.status() != expected
                        ? new Outcome(current, notAllowed(current))
                        : step.run(locked, current, team));
    }

    private RosterSwap close(Seen seen, UUID by, SwapStatus next, Predicate<RosterSwap> allowed) {
        return run(seen, by, false, (locked, current, team) -> {
            if (!allowed.test(current)) {
                return new Outcome(current, notAllowed(current));
            }
            RosterSwap closed = current.closed(next, null, clock.instant());
            write(closed, current.status());
            events.closed(seen.roster(), closed, by);
            return new Outcome(closed, null);
        });
    }

    /**
     * 근무표를 잠그고 모임과 요청을 다시 읽어 {@code step}을 한다 — 잠그기 전에 본 모임장·모임 상태·근무할 멤버·자리는 그사이 바뀌었을 수 있다(모임장
     * 넘기기·모임 끝내기·근무표에서 빼기·다른 사람이 맡기). 모임장의 일({@code asOwner})은 진행 중인 모임의 지금 모임장인지, 그 밖은 진행 중인 모임의
     * 멤버이고 지금도 자리가 있는지 본다. 막히면 아무것도 쓰지 않고 던진다. 닫은 것은 남아야 해서 결과의 오류는 잠금 밖에서 던진다.
     */
    private RosterSwap run(Seen seen, UUID userId, boolean asOwner, Step step) {
        UUID swapId = seen.swap().id();
        UUID rosterId = seen.roster().id();
        UUID teamId = seen.roster().teamId();
        Outcome outcome = rosters.locked(rosterId, locked -> {
                    RosterTeam team = asOwner ? gate.writable(userId, rosterId) : gate.activeMember(userId, teamId);
                    RosterSwap current = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
                    requireSeat(current, userId, team, rosters.rostersWithMember(teamId, userId));
                    return step.run(locked, current, team);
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

    /** 다른 물은 사람이 먼저 맡았다 — 지금 상태는 싣지 않는다(맡은 뒤의 일은 그 사람들의 것이다). */
    private static RosterSwapStateException taken(RosterSwap swap) {
        return new RosterSwapStateException(swap.id(), null, RosterSwapStateException.Reason.TAKEN);
    }

    private static RosterSwapStateException notAllowed(RosterSwap swap) {
        return new RosterSwapStateException(swap.id(), swap.status(), RosterSwapStateException.Reason.NOT_ALLOWED);
    }
}
