package com.jaeychoi.omnime.domain.roster.swap;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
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
import com.jaeychoi.omnime.domain.roster.RosterSummary;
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
     * 모임장이 아니면 <b>지금 그 근무표의 근무할 멤버</b>여야 본다 — 근무표에서 빠진 사람(모임장이 뺐든 모임을 떠났든)은 자기가 걸렸던 요청도 없는
     * 것과 같다. 근무표의 다른 화면(게시된 표·내 근무)과 같은 문이다.
     *
     * @throws RosterSwapNotFoundException 요청한 사람·상대·모임장·물은 사람이 아니거나, 근무표에서 빠졌거나, 근무표를 지웠다
     * @throws RosterSwapStateException 대신할 사람 찾기를 다른 물은 사람이 먼저 맡았다({@code TAKEN})
     */
    public SwapView get(UUID userId, UUID swapId) {
        RosterSwap swap = swaps.find(swapId).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        Roster roster = rosters.find(swap.rosterId()).orElseThrow(() -> new RosterSwapNotFoundException(swapId));
        RosterTeam team = teams.requireMember(userId, roster.teamId());
        boolean owner = team.isOwner(userId);
        if (!owner && !rosters.rostersWithMember(roster.teamId(), userId).contains(roster.id())) {
            throw new RosterSwapNotFoundException(swapId);
        }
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

    /**
     * 나에게 온 근무 바꾸기와 내가 보낸 것(기획 2026-10-30 Q3) — 모임 상세 근무표 카드의 "답할 근무 바꾸기 N"과 Omni의 "나한테 온 거 있어?"가 같은
     * 자료를 쓴다. 열린 요청만이고 닫힌 것은 근무 상세·게시된 표의 "바뀐 칸"에 남는다.
     *
     * @param toAnswer 내가 답할 것 — 수락을 기다리는 요청의 상대이거나, 아직 아무도 맡지 않은 대신할 사람 찾기에서 물은 사람인데 답하지 않았다.
     *     마감이 이른 것부터
     * @param sent 내가 보낸 열린 요청 — 마감이 이른 것부터
     */
    public record Mine(List<SwapView> toAnswer, List<SwapView> sent) {

        public Mine {
            toAnswer = List.copyOf(toAnswer);
            sent = List.copyOf(sent);
        }
    }

    /**
     * 이 모임에서 내가 근무할 멤버인 게시된 근무표마다 열린 요청을 본다. 줄마다 {@link #get}과 같은 보는 범위·바꾼 뒤 모양이다 — 물은 사람에게는 자기
     * 초대 한 줄과 자기가 맡는다고 센 모양, 요청한 사람에게는 물은 사람 모두.
     *
     * @throws RuntimeException 모임 멤버가 아니다(모임 쪽 예외 그대로)
     */
    public Mine mine(UUID userId, UUID teamId) {
        RosterTeam team = teams.requireMember(userId, teamId);
        boolean owner = team.isOwner(userId);
        Set<UUID> working = rosters.rostersWithMember(teamId, userId);
        List<SwapView> toAnswer = new ArrayList<>();
        List<SwapView> sent = new ArrayList<>();
        for (RosterSummary summary : rosters.listByTeam(teamId)) {
            Roster roster = summary.roster();
            if (!roster.isPublished() || !working.contains(roster.id())) {
                continue;
            }
            List<RosterSwap> open = swaps.open(roster.id());
            if (open.isEmpty()) {
                continue;
            }
            Map<UUID, List<SwapInvitee>> invitees = swaps.invitees(open.stream()
                    .filter(swap -> swap.kind() == SwapKind.OPEN_CALL)
                    .map(RosterSwap::id)
                    .toList());
            Optional<Board> board = board(roster.id());
            for (RosterSwap swap : open) {
                List<SwapInvitee> asked = invitees.getOrDefault(swap.id(), List.of());
                if (awaitsAnswer(swap, userId, asked)) {
                    List<SwapInvitee> mineOnly = asked.stream()
                            .filter(invitee -> invitee.userId().equals(userId))
                            .toList();
                    RosterSwap counted = swap.awaitingTaker() ? swap.takenBy(userId, swap.updatedAt()) : swap;
                    toAnswer.add(new SwapView(
                            swap,
                            roster,
                            owner,
                            board.flatMap(found -> checkOf(found, counted)).orElse(null),
                            mineOnly));
                } else if (userId.equals(swap.requesterId())) {
                    sent.add(new SwapView(
                            swap,
                            roster,
                            owner,
                            board.flatMap(found -> checkOf(found, swap)).orElse(null),
                            asked));
                }
            }
        }
        Comparator<SwapView> byDeadline = Comparator.comparing(
                        (SwapView view) -> view.swap().deadline())
                .thenComparing(view -> view.swap().id());
        toAnswer.sort(byDeadline);
        sent.sort(byDeadline);
        return new Mine(toAnswer, sent);
    }

    /**
     * 근무표마다 내가 답할 열린 요청 수(근무표 카드의 "답할 근무 바꾸기 N") — {@link #mine}의 {@code toAnswer}와 같은 기준이다. 보는 자리는 부르는
     * 쪽이 이미 가렸다(그 근무표의 근무할 멤버). 없는 근무표는 0이다.
     */
    public int toAnswerCount(UUID userId, UUID rosterId) {
        List<RosterSwap> open = swaps.open(rosterId);
        if (open.isEmpty()) {
            return 0;
        }
        Map<UUID, List<SwapInvitee>> invitees = swaps.invitees(open.stream()
                .filter(swap -> swap.kind() == SwapKind.OPEN_CALL)
                .map(RosterSwap::id)
                .toList());
        return (int) open.stream()
                .filter(swap -> awaitsAnswer(swap, userId, invitees.getOrDefault(swap.id(), List.of())))
                .count();
    }

    /** 내 답을 기다리는가 — 요청한 사람과 차단 관계가 된 물은 사람에게는 없는 것과 같다(그 요청을 볼 수 없다). */
    private boolean awaitsAnswer(RosterSwap swap, UUID userId, List<SwapInvitee> invitees) {
        if (!swap.awaitsAnswerFrom(userId, invitees)) {
            return false;
        }
        return userId.equals(swap.targetId()) || !blocks.between(swap.requesterId(), userId);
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
        CellChange change = swap.change(board.published());
        List<RosterAssignment> after = change.applyTo(board.cells());
        SwapCell from = swap.fromCell();
        LocalDate requesterDay = swap.toCell().map(SwapCell::date).orElse(from.date());
        UUID requester = board.member(swap.requesterId()).orElseThrow().memberId();
        UUID target = board.member(swap.targetId()).orElseThrow().memberId();
        return Optional.of(new SwapView.Check(
                board.evaluate(change),
                board.rules().loadOf(after, requester, requesterDay),
                board.rules().loadOf(after, target, from.date()),
                board.published().accounts()));
    }
}
