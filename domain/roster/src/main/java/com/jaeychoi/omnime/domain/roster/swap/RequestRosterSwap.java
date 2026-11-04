package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.ShiftLoad;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.rules.SwapRules;
import com.jaeychoi.omnime.domain.roster.swap.InvalidRosterSwapException.Reason;
import com.jaeychoi.omnime.domain.roster.swap.SwapGuard.Board;

import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기를 청한다 — 후보를 보고(화면 2절·2-1 ①) 맞교환·넘기기 요청을 만든다(근무 바꾸기 서버 설계 3·7절). 게시된 근무표의 근무할 멤버가
 * 자기 근무에 대해서만 한다(모임장도 근무하면 같은 흐름, Q7).
 *
 * <ul>
 *   <li>맞교환 후보 — 같은 근무표의 다른 멤버 칸 중, 서로의 포지션을 할 수 있고, 받을 날에 "안 돼요"가 아니고, 바꾼 뒤 두 사람 모두 반드시 지킬
 *       조건을 지키는 칸(근무표 경계 포함). 같은 날 같은 근무끼리·이미 받을 근무가 있는 칸·마감이 지난 칸은 바꿀 것이 없어 뺀다.
 *   <li>넘기기(대신할 사람 찾기도 같은 후보) — 그날 쉬는 멤버 중 그 포지션을 할 수 있고 맡아도 조건을 지키는 사람. 그날 다른 근무가 있는 사람은
 *       맞교환 후보다.
 *   <li>차단 관계(어느 쪽이든)인 사람은 후보에 아예 없고 요청할 수도 없다 — 까닭은 말하지 않는다.
 * </ul>
 *
 * 요청은 근무표 행을 잠근 뒤 게시본으로 모두 다시 본다 — 근무 바꾸기가 켜져 있는지, 내 칸·상대 칸이 게시본에 있는지, 상대가 지금 근무할 멤버이고
 * 모임 멤버이며 차단 관계가 아닌지, 마감 전인지, 걸린 근무에 열린 요청이 없는지(W4), 바꾼 뒤 조건을 어기지 않는지(어기면 409, Q3). 대신할 사람
 * 찾기는 상대 대신 그 순간 고를 수 있는 넘기기 후보 모두를 물은 사람으로 적는다({@link #openCall}).
 */
@RequiredArgsConstructor
public class RequestRosterSwap {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster check;
    private final RosterSwaps swaps;
    private final RosterBlocks blocks;
    private final RosterSwapEvents events;
    private final Clock clock;

    /**
     * @param toDate 맞교환의 상대 칸 날짜. 넘기기는 비운다
     * @param toShiftId 맞교환의 상대 칸 근무. 넘기기는 비운다
     * @param message 하고 싶은 말. 비면 없음
     */
    public record NewSwap(
            SwapKind kind,
            LocalDate fromDate,
            String fromShiftId,
            UUID targetUserId,
            LocalDate toDate,
            String toShiftId,
            String message) {}

    /**
     * @throws RosterNotFoundException 게시된 근무표의 모임장·근무할 멤버가 아니다(404)
     * @throws InvalidRosterSwapException 종류가 없거나 그 칸이 내 근무가 아니다(400)
     * @throws RosterSwapStateException 근무 바꾸기를 꺼 두었다({@code DISABLED}), 마감이 지났다({@code EXPIRED}), 이 근무에 열린 요청이
     *     있다({@code SHIFT_BUSY})
     */
    public SwapCandidates candidates(UUID userId, UUID rosterId, LocalDate date, String shiftId, SwapKind kind) {
        if (kind == null) {
            throw new InvalidRosterSwapException(Reason.INVALID_KIND, "a swap kind is required");
        }
        RosterGate.PublishedView view = gate.readablePublished(userId, rosterId);
        Board board = SwapGuard.board(view.snapshot(), check);
        Roster roster = board.roster();
        SwapRules rules = roster.rules().swap();
        Instant now = clock.instant();
        RosterAssignment from = ownCell(board, userId, date, shiftId);
        requireEnabled(rules);
        Instant deadline =
                SwapGuard.deadlineOf(roster, List.of(SwapCell.of(SwapCell.Side.FROM, from)), rules.lockHours());
        if (!now.isBefore(deadline)) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.EXPIRED);
        }
        Set<CellKey> busy = busyCells(rosterId);
        if (busy.contains(from.key())) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.SHIFT_BUSY);
        }
        Instant alertedAt = kind == SwapKind.OPEN_CALL
                ? swaps.ownerAlertedAt(rosterId, from.key()).orElse(null)
                : null;
        return new SwapCandidates(
                roster,
                kind,
                from,
                deadline,
                candidatesOf(board, view.team(), userId, from, kind, rules, busy, now),
                alertedAt,
                board.published().accounts());
    }

    /**
     * 모임장에게 알리기 결과.
     *
     * @param alertedAt 처음 알린 때
     * @param alreadyAlerted 이번이 아니라 전에 이미 알렸다 — 알림은 다시 가지 않는다
     */
    public record ShiftOwnerAlert(Instant alertedAt, boolean alreadyAlerted) {}

    /**
     * 대신할 사람 찾기에 물을 사람이 0명이라 요청을 만들 수 없는 근무에서 모임장에게 알린다(화면 2-2 ① [모임장에게 알리기]) — 모임장에게 한 통,
     * 그 사람의 그 근무에 한 번뿐이다. 근무표 행을 잠근 뒤 게시본으로 모두 다시 본다(앱이 0명이라고 한 것을 믿지 않는다): 내 칸인지, 근무 바꾸기가
     * 켜져 있는지, 마감 전인지, 이 근무에 열린 요청이 없는지, 지금도 고를 수 있는 넘기기 후보가 0명인지, 내가 모임장이 아닌지. 이미 알렸으면 그때를
     * 돌려주고 다시 보내지 않는다.
     *
     * @throws RosterNotFoundException 게시된 근무표의 모임장·근무할 멤버가 아니다(404)
     * @throws RuntimeException 모임이 끝났다(모임 쪽 예외 그대로, 410)
     * @throws InvalidRosterSwapException 그 칸이 내 근무가 아니다({@code CELL_NOT_FOUND}, 400)
     * @throws RosterSwapStateException 꺼 두었다({@code DISABLED}), 마감이 지났다({@code EXPIRED}), 이 근무에 열린 요청이 있다({@code
     *     SHIFT_BUSY}), 맡을 수 있는 사람이 있다({@code HAS_CANDIDATES}), 모임장 자신의 근무다({@code OWNER_EDITS})
     */
    public ShiftOwnerAlert alertOwner(UUID userId, UUID rosterId, LocalDate date, String shiftId) {
        UUID teamId = gate.writablePublished(userId, rosterId).team().id();
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.activeMember(userId, teamId);
                    Board board = SwapGuard.board(locked, check);
                    Roster roster = board.roster();
                    RosterAssignment from = ownCell(board, userId, date, shiftId);
                    SwapRules rules = roster.rules().swap();
                    requireEnabled(rules);
                    if (team.isOwner(userId)) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.OWNER_EDITS);
                    }
                    Instant deadline = SwapGuard.deadlineOf(
                            roster, List.of(SwapCell.of(SwapCell.Side.FROM, from)), rules.lockHours());
                    if (!now.isBefore(deadline)) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.EXPIRED);
                    }
                    Set<CellKey> busy = busyCells(rosterId);
                    if (busy.contains(from.key())) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.SHIFT_BUSY);
                    }
                    boolean anyone =
                            candidatesOf(board, team, userId, from, SwapKind.OPEN_CALL, rules, busy, now).stream()
                                    .anyMatch(SwapCandidate::selectable);
                    if (anyone) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.HAS_CANDIDATES);
                    }
                    if (!swaps.markOwnerAlerted(rosterId, from.key(), now)) {
                        return new ShiftOwnerAlert(
                                swaps.ownerAlertedAt(rosterId, from.key()).orElse(now), true);
                    }
                    events.shiftOwnerAlerted(roster, userId, from.date(), from.shiftId());
                    return new ShiftOwnerAlert(now, false);
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /** 후보 — 고를 수 있는 것 먼저, 그 안에서 근무 수가 적은 사람부터. 차단 관계·모임 밖·떠난 사람은 아예 없다. */
    private List<SwapCandidate> candidatesOf(
            Board board,
            RosterTeam team,
            UUID userId,
            RosterAssignment from,
            SwapKind kind,
            SwapRules rules,
            Set<CellKey> busy,
            Instant now) {
        RosterMember me = board.member(userId).orElseThrow();
        Set<UUID> blocked = blocks.of(userId);
        List<SwapCandidate> found = new ArrayList<>();
        for (RosterMember other : board.published().members()) {
            if (other.left()
                    || other.guest()
                    || other.isAccount(userId)
                    || !team.memberIds().contains(other.accountId())
                    || blocked.contains(other.accountId())) {
                continue;
            }
            if (kind == SwapKind.SWAP) {
                for (RosterAssignment theirs : board.cells()) {
                    if (theirs.memberId().equals(other.memberId()) && swappable(board, from, theirs, rules, now)) {
                        found.add(classify(board, me, other, from, theirs, busy));
                    }
                }
            } else if (!board.worksOn(other.memberId(), from.date())) {
                found.add(classify(board, me, other, from, null, busy));
            }
        }
        found.sort(Comparator.comparing((SwapCandidate candidate) -> !candidate.selectable())
                .thenComparingInt(candidate -> candidate.load().workDays())
                .thenComparing(candidate ->
                        candidate.to() == null ? from.date() : candidate.to().date())
                .thenComparing(SwapCandidate::userId));
        return found;
    }

    /**
     * @throws RosterNotFoundException 게시된 근무표의 모임장·근무할 멤버가 아니다(404)
     * @throws RuntimeException 모임이 끝났다(모임 쪽 예외 그대로, 410)
     * @throws InvalidRosterSwapException 칸·상대·포지션·"안 돼요"·말이 맞지 않는다, 대신할 사람 찾기에 상대를 적었다(400)
     * @throws RosterSwapStateException 꺼 두었다·마감이 지났다·열린 요청이 있다·대신할 사람 찾기에 물을 사람이 없다(409)
     * @throws RosterSwapBreaksConditionsException 바꾼 뒤 반드시 지킬 조건을 어긴다(409)
     */
    public RosterSwap request(UUID userId, UUID rosterId, NewSwap input) {
        if (input.kind() == null) {
            throw new InvalidRosterSwapException(Reason.INVALID_KIND, "a swap kind is required");
        }
        UUID teamId = gate.writablePublished(userId, rosterId).team().id();
        String message = messageOf(input.message());
        Instant now = clock.instant();
        return rosters.locked(rosterId, locked -> {
                    RosterTeam team = gate.activeMember(userId, teamId);
                    Board board = SwapGuard.board(locked, check);
                    Roster roster = board.roster();
                    RosterAssignment from = ownCell(board, userId, input.fromDate(), input.fromShiftId());
                    SwapRules rules = roster.rules().swap();
                    requireEnabled(rules);
                    if (input.kind() == SwapKind.OPEN_CALL) {
                        return openCall(board, team, userId, from, rules, input.targetUserId(), message, now);
                    }
                    RosterMember me = board.member(userId).orElseThrow();
                    RosterMember target = target(board, team, userId, input.targetUserId());
                    List<SwapCell> cells = new ArrayList<>();
                    cells.add(SwapCell.of(SwapCell.Side.FROM, from));
                    RosterAssignment to = null;
                    if (input.kind() == SwapKind.SWAP) {
                        to = board.cell(target.memberId(), input.toDate(), input.toShiftId())
                                .orElseThrow(() -> new InvalidRosterSwapException(
                                        Reason.CELL_NOT_FOUND, "the counterpart has no such shift"));
                        if (!distinct(board, from, to)) {
                            throw new InvalidRosterSwapException(Reason.SAME_SHIFT, "the swap changes nothing");
                        }
                        cells.add(SwapCell.of(SwapCell.Side.TO, to));
                    } else if (board.worksOn(target.memberId(), from.date())) {
                        throw new InvalidRosterSwapException(
                                Reason.TARGET_WORKS_THAT_DAY, "the counterpart works that day");
                    }
                    if (!target.canDo(from.positionId()) || (to != null && !me.canDo(to.positionId()))) {
                        throw new InvalidRosterSwapException(
                                Reason.POSITION_NOT_ALLOWED, "a member cannot work the position they would take");
                    }
                    if (board.rules().unavailable(target.memberId(), from.date())
                            || (to != null && board.rules().unavailable(me.memberId(), to.date()))) {
                        throw new InvalidRosterSwapException(
                                Reason.MEMBER_UNAVAILABLE, "a member is unavailable on the day they would take");
                    }
                    Instant deadline = SwapGuard.deadlineOf(roster, cells, rules.lockHours());
                    if (!now.isBefore(deadline)) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.EXPIRED);
                    }
                    Set<CellKey> busy = busyCells(rosterId);
                    if (cells.stream().anyMatch(cell -> busy.contains(cell.key()))) {
                        throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.SHIFT_BUSY);
                    }
                    RosterSwap swap = RosterSwap.create(
                            rosterId,
                            input.kind(),
                            userId,
                            target.accountId(),
                            message,
                            deadline,
                            rules.ownerApproval(),
                            cells,
                            now);
                    List<ConditionViolation> breaks = board.evaluate(swap.change(board.published()));
                    if (!breaks.isEmpty()) {
                        throw new RosterSwapBreaksConditionsException(
                                breaks, board.published().accounts());
                    }
                    swaps.insert(swap);
                    events.requested(roster, swap);
                    return swap;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }

    /**
     * 대신할 사람 찾기(근무 바꾸기 서버 설계 5절) — 지금 고를 수 있는 넘기기 후보 모두에게 묻는다. 물을 사람은 서버가 정하고 빼지 않는다(Q8 — 고르려면
     * 넘기기). 물을 때의 후보를 그대로 적어 둔다. 물을 사람이 없으면 요청을 만들지 않는다(409 {@code NO_CANDIDATES}).
     */
    private RosterSwap openCall(
            Board board,
            RosterTeam team,
            UUID userId,
            RosterAssignment from,
            SwapRules rules,
            UUID targetUserId,
            String message,
            Instant now) {
        if (targetUserId != null) {
            throw new InvalidRosterSwapException(Reason.INVALID_TARGET, "a call for a stand-in names no one");
        }
        List<SwapCell> cells = List.of(SwapCell.of(SwapCell.Side.FROM, from));
        Instant deadline = SwapGuard.deadlineOf(board.roster(), cells, rules.lockHours());
        if (!now.isBefore(deadline)) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.EXPIRED);
        }
        Set<CellKey> busy = busyCells(board.roster().id());
        if (busy.contains(from.key())) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.SHIFT_BUSY);
        }
        List<UUID> invitees = candidatesOf(board, team, userId, from, SwapKind.OPEN_CALL, rules, busy, now).stream()
                .filter(SwapCandidate::selectable)
                .map(SwapCandidate::userId)
                .toList();
        if (invitees.isEmpty()) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.NO_CANDIDATES);
        }
        RosterSwap swap = RosterSwap.create(
                board.roster().id(),
                SwapKind.OPEN_CALL,
                userId,
                null,
                message,
                deadline,
                rules.ownerApproval(),
                cells,
                now);
        swaps.insert(swap);
        swaps.invite(swap.id(), invitees);
        events.invited(board.roster(), swap, invitees);
        return swap;
    }

    private SwapCandidate classify(
            Board board,
            RosterMember me,
            RosterMember other,
            RosterAssignment from,
            RosterAssignment theirs,
            Set<CellKey> busy) {
        CellChange change = changeOf(me.memberId(), other.memberId(), from, theirs);
        ShiftLoad load = board.rules().loadOf(change.applyTo(board.cells()), other.memberId(), from.date());
        SwapCandidate.Reason reason = null;
        List<ConditionViolation> breaks = List.of();
        if (!other.canDo(from.positionId()) || (theirs != null && !me.canDo(theirs.positionId()))) {
            reason = SwapCandidate.Reason.POSITION_NOT_ALLOWED;
        } else if (board.rules().unavailable(other.memberId(), from.date())
                || (theirs != null && board.rules().unavailable(me.memberId(), theirs.date()))) {
            reason = SwapCandidate.Reason.UNAVAILABLE;
        } else if (theirs != null && busy.contains(theirs.key())) {
            reason = SwapCandidate.Reason.SHIFT_BUSY;
        } else {
            breaks = board.evaluate(change);
            reason = breaks.isEmpty() ? null : SwapCandidate.Reason.BREAKS_CONDITIONS;
        }
        return new SwapCandidate(other.accountId(), theirs, reason, breaks, load);
    }

    /** 요청과 같은 바꿈({@link RosterSwap#changeOf}) — 두 사람은 근무 멤버 번호. */
    private static CellChange changeOf(UUID me, UUID other, RosterAssignment from, RosterAssignment theirs) {
        return RosterSwap.changeOf(
                me,
                other,
                SwapCell.of(SwapCell.Side.FROM, from),
                theirs == null ? null : SwapCell.of(SwapCell.Side.TO, theirs));
    }

    /** 맞교환으로 바꿀 것이 있는 상대 칸 — 같은 날 같은 근무가 아니고, 서로 받을 근무를 이미 하지 않고, 상대 칸도 마감 전이다. */
    private static boolean swappable(
            Board board, RosterAssignment from, RosterAssignment theirs, SwapRules rules, Instant now) {
        return distinct(board, from, theirs)
                && SwapGuard.beforeDeadline(board.roster(), theirs, rules.lockHours(), now);
    }

    private static boolean distinct(Board board, RosterAssignment from, RosterAssignment theirs) {
        if (from.date().equals(theirs.date()) && from.shiftId().equals(theirs.shiftId())) {
            return false;
        }
        return board.cell(from.memberId(), theirs.date(), theirs.shiftId()).isEmpty()
                && board.cell(theirs.memberId(), from.date(), from.shiftId()).isEmpty();
    }

    private Set<CellKey> busyCells(UUID rosterId) {
        return swaps.open(rosterId).stream()
                .flatMap(swap -> swap.cells().stream())
                .map(SwapCell::key)
                .collect(Collectors.toSet());
    }

    /** 내 근무 — 지금 근무할 멤버이고 게시본에 그 칸이 있다. */
    private static RosterAssignment ownCell(Board board, UUID userId, LocalDate date, String shiftId) {
        Optional<RosterMember> me = board.member(userId);
        if (me.isEmpty() || date == null || shiftId == null) {
            throw new InvalidRosterSwapException(Reason.CELL_NOT_FOUND, "not your shift");
        }
        return board.cell(me.get().memberId(), date, shiftId)
                .orElseThrow(() -> new InvalidRosterSwapException(Reason.CELL_NOT_FOUND, "not your shift"));
    }

    private RosterMember target(Board board, RosterTeam team, UUID userId, UUID targetId) {
        Optional<RosterMember> row = targetId == null ? Optional.empty() : board.member(targetId);
        if (row.isEmpty()
                || targetId.equals(userId)
                || !team.memberIds().contains(targetId)
                || blocks.between(userId, targetId)) {
            throw new InvalidRosterSwapException(Reason.INVALID_TARGET, "not a member you can swap with");
        }
        return row.get();
    }

    private static void requireEnabled(SwapRules rules) {
        if (!rules.enabled()) {
            throw new RosterSwapStateException(null, null, RosterSwapStateException.Reason.DISABLED);
        }
    }

    private static String messageOf(String message) {
        String stripped = message == null ? "" : message.strip();
        if (stripped.isEmpty()) {
            return null;
        }
        if (stripped.codePointCount(0, stripped.length()) > RosterSwap.MAX_MESSAGE_LENGTH) {
            throw new InvalidRosterSwapException(Reason.MESSAGE_TOO_LONG, "swap message is too long");
        }
        return stripped;
    }
}
