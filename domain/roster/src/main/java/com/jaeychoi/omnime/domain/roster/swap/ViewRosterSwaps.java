package com.jaeychoi.omnime.domain.roster.swap;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.swap.SwapGuard.Board;

import lombok.RequiredArgsConstructor;

/**
 * 근무 바꾸기 보기. <b>요청 줄은 요청한 사람·상대·모임장만 본다</b> — 그 밖은 없는 것과 같다(404). 열린 요청은 지금 게시본으로 바꾼 뒤 모양을 다시
 * 세어 함께 준다(받는 쪽 시트의 숫자·빨간 줄, 모임장 승인 시트의 "조건 모두 지켜요").
 *
 * <p>대신할 사람 찾기는 물은 사람도 본다 — 맡은 사람이 생기기 전까지, 자기 초대만(물은 사람 목록에 자기 한 줄, 바꾼 뒤 모양은 자기가 맡는다고 셈).
 * 맡은 사람이 생긴 뒤의 다른 물은 사람은 409 {@code TAKEN}("다른 멤버가 맡았어요"). 물은 사람 모두와 답은 요청한 사람과 모임장만 본다(화면 2-2 ②).
 */
@RequiredArgsConstructor
public class ViewRosterSwaps {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterTeams teams;
    private final CheckRoster check;
    private final RosterSwaps swaps;
    private final RosterBlocks blocks;

    /**
     * @throws RosterSwapNotFoundException 요청한 사람·상대·모임장·물은 사람이 아니거나 근무표를 지웠다
     * @throws RosterSwapStateException 대신할 사람 찾기를 다른 물은 사람이 먼저 맡았다({@code TAKEN})
     */
    public SwapView get(UUID userId, UUID swapId) {
        RosterSwap swap = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        Roster roster = rosters.find(swap.rosterId()).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        RosterTeam team = teams.requireMember(userId, roster.teamId());
        boolean owner = team.isOwner(userId);
        List<SwapInvitee> invitees = swap.kind() == SwapKind.OPEN_CALL ? swaps.invitees(swapId) : List.of();
        SwapGuard.Seat seat = SwapGuard.seatOf(swap, userId, owner, invitees, blocks)
                .orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        if (seat == SwapGuard.Seat.PASSED_OVER) {
            throw new RosterSwapStateException(swapId, null, RosterSwapStateException.Reason.TAKEN);
        }
        boolean seesAll = seat == SwapGuard.Seat.REQUESTER || seat == SwapGuard.Seat.OWNER;
        List<SwapInvitee> shown = seesAll
                ? invitees
                : invitees.stream()
                        .filter(invitee -> invitee.userId().equals(userId))
                        .toList();
        // 아직 아무도 맡지 않았으면 물은 사람에게는 자기가 맡는다고 센 모양을 준다 — "맡으면 12월 근무 18일 · 연속 3일째"와 빨간 줄.
        boolean asked = swap.awaitingTaker()
                && shown.stream().anyMatch(invitee -> invitee.userId().equals(userId));
        RosterSwap counted = asked ? swap.takenBy(userId, swap.updatedAt()) : swap;
        Optional<Board> board = swap.status().open() ? board(roster.id()) : Optional.empty();
        return new SwapView(
                swap,
                roster,
                owner,
                board.flatMap(found -> checkOf(found, counted)).orElse(null),
                shown);
    }

    /** 근무표의 요청(모임장), 최근 것부터 — 승인 대기 목록은 {@code PENDING_APPROVAL}. {@code statuses}가 비면 전부. */
    public List<SwapView> list(UUID ownerId, UUID rosterId, Set<SwapStatus> statuses) {
        Roster roster = gate.readable(ownerId, rosterId);
        List<RosterSwap> found = swaps.listByRoster(rosterId, statuses);
        Optional<Board> board =
                found.stream().anyMatch(swap -> swap.status().open()) ? board(rosterId) : Optional.empty();
        Map<UUID, List<SwapInvitee>> invitees = swaps.invitees(found.stream()
                .filter(swap -> swap.kind() == SwapKind.OPEN_CALL)
                .map(RosterSwap::id)
                .toList());
        return found.stream()
                .map(swap -> new SwapView(
                        swap,
                        roster,
                        true,
                        swap.status().open()
                                ? board.flatMap(open -> checkOf(open, swap)).orElse(null)
                                : null,
                        invitees.getOrDefault(swap.id(), List.of())))
                .toList();
    }

    /**
     * 게시된 표에 다는 것 — 진행 중인 바꾸기는 그 요청의 두 사람과 모임장에게만, 바뀐 칸은 표를 보는 사람 모두에게.
     *
     * @param view {@link RosterGate#readablePublished}가 이미 들여보낸 자리
     */
    public PublishedSwaps onPublished(UUID viewerId, RosterGate.PublishedView view) {
        UUID rosterId = view.snapshot().roster().id();
        Map<CellKey, RosterSwap> open = new HashMap<>();
        swaps.open(rosterId).stream()
                .filter(swap -> view.owner() || swap.involves(viewerId))
                .forEach(swap -> swap.cells().forEach(cell -> open.put(cell.key(), swap)));
        Map<CellKey, UUID> swapped = swaps.swappedCells(rosterId);
        Map<UUID, RosterSwap> applied = swapped.isEmpty()
                ? Map.of()
                : swaps.listByRoster(rosterId, Set.of(SwapStatus.APPLIED)).stream()
                        .collect(Collectors.toMap(RosterSwap::id, Function.identity()));
        Map<CellKey, RosterSwap> marks = new HashMap<>();
        swapped.forEach((key, swapId) -> {
            RosterSwap swap = applied.get(swapId);
            if (swap != null) {
                marks.put(key, swap);
            }
        });
        return new PublishedSwaps(open, marks);
    }

    private Optional<Board> board(UUID rosterId) {
        Optional<RosterSnapshot> published = rosters.publishedSnapshot(rosterId);
        return published.map(snapshot -> SwapGuard.board(snapshot, check));
    }

    /** 게시본과 아직 맞는 열린 요청만 센다 — 두 사람이 지금 근무할 멤버이고 걸린 칸이 그대로다. */
    private static Optional<SwapView.Check> checkOf(Board board, RosterSwap swap) {
        if (board.member(swap.requesterId()).isEmpty()
                || swap.targetId() == null
                || board.member(swap.targetId()).isEmpty()
                || !SwapGuard.fits(board, swap)) {
            return Optional.empty();
        }
        CellChange change = swap.change();
        List<RosterAssignment> after = change.applyTo(board.cells());
        SwapCell from = swap.fromCell();
        LocalDate requesterDay = swap.toCell().map(SwapCell::date).orElse(from.date());
        return Optional.of(new SwapView.Check(
                board.evaluate(change),
                board.rules().loadOf(after, swap.requesterId(), requesterDay),
                board.rules().loadOf(after, swap.targetId(), from.date())));
    }
}
