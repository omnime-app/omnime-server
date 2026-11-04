package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.roster.CellKey;
import com.jaeychoi.omnime.domain.roster.LinkedCell;
import com.jaeychoi.omnime.domain.roster.LockedRoster;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterTeam;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.domain.roster.check.ConditionViolation;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.manage.CheckRoster;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap.ClosedReason;

/**
 * 근무 바꾸기의 쓰기마다 서버가 다시 보는 것(근무 바꾸기 서버 설계 3절 "서버는 앱을 믿지 않는다") — 앱이 버튼을 꺼 두는 것에 기대지 않는다.
 *
 * <ul>
 *   <li>마감 — 걸린 칸 중 가장 이른 근무 시작 − 바꿀 수 있는 때(근무표 시간대). 근무가 이미 시작했으면 늘 지났다.
 *   <li>사람 — 두 사람 모두 지금 근무할 멤버(떠나지 않은)이고 모임 멤버이며 어느 쪽으로든 차단 관계가 아니다.
 *   <li>칸 — 걸린 칸이 게시된 근무표에 그대로 있고(사람·날·근무·포지션), 들어올 자리에 이미 같은 근무가 없다. 넘기기 상대는 그날 쉰다.
 *   <li>조건 — 바꾼 뒤 모양으로 바뀐 사람들만 반드시 지킬 조건을 다시 센다({@link RosterRules#evaluateChange}).
 * </ul>
 */
final class SwapGuard {

    private SwapGuard() {}

    /** 게시된 근무표 한 장과 그 규칙 검사 — 바꾸기의 판단은 늘 게시본으로 한다(다듬던 초안이 아니라). */
    record Board(RosterSnapshot published, RosterRules rules) {

        Roster roster() {
            return published.roster();
        }

        List<RosterAssignment> cells() {
            return published.assignments();
        }

        /** 이 회원의 지금 근무할 멤버 줄. */
        Optional<RosterMember> member(UUID userId) {
            return published.memberOf(userId).filter(member -> !member.left());
        }

        /** 이 사람(근무 멤버 번호)의 그 칸. */
        Optional<RosterAssignment> cell(UUID memberId, LocalDate date, String shiftId) {
            CellKey key = new CellKey(memberId, date, shiftId);
            return cells().stream().filter(cell -> cell.key().equals(key)).findFirst();
        }

        /** 이 사람(근무 멤버 번호)이 그날 근무하나. */
        boolean worksOn(UUID memberId, LocalDate date) {
            return cells().stream()
                    .anyMatch(cell ->
                            cell.memberId().equals(memberId) && cell.date().equals(date));
        }

        List<ConditionViolation> evaluate(CellChange change) {
            return rules.evaluateChange(cells(), change);
        }
    }

    /** 이미 읽은 게시본으로. */
    static Board board(RosterSnapshot published, CheckRoster check) {
        return new Board(published, new RosterRules(check.sheetOf(published)));
    }

    /** 잠근 근무표의 게시된 revision으로 — 잠근 뒤 다시 읽는다. */
    static Board board(LockedRoster locked, CheckRoster check) {
        RosterSnapshot draft = locked.snapshot();
        List<RosterAssignment> published = draft.roster().isPublished()
                ? locked.linkedCells(draft.roster().publishedRevision()).stream()
                        .map(LinkedCell::cell)
                        .toList()
                : List.of();
        return board(new RosterSnapshot(draft.roster(), draft.members(), draft.dayDemands(), published), check);
    }

    /** 걸린 칸 중 가장 이른 근무 시작 − 바꿀 수 있는 때. 근무 시각은 근무표 시간대의 벽시계다. */
    static Instant deadlineOf(Roster roster, Collection<SwapCell> cells, int lockHours) {
        return cells.stream()
                .map(cell -> roster.rules()
                        .shift(cell.shiftId())
                        .startOn(cell.date())
                        .atZone(roster.timezone())
                        .toInstant())
                .min(Instant::compareTo)
                .orElseThrow()
                .minus(Duration.ofHours(lockHours));
    }

    /** 칸 하나의 마감 — 후보를 고를 때 상대의 칸이 아직 바꿀 수 있는지 본다. */
    static boolean beforeDeadline(Roster roster, RosterAssignment cell, int lockHours, Instant now) {
        return now.isBefore(deadlineOf(roster, List.of(SwapCell.of(SwapCell.Side.TO, cell)), lockHours));
    }

    /**
     * 열린 요청이 아직 맞는가 — 맞지 않으면 STALE로 닫을 까닭. 사람(떠남·모임 밖·차단)을 먼저, 그다음 칸을 본다.
     *
     * @param team 지금 모임 멤버
     */
    static Optional<ClosedReason> staleReason(Board board, RosterSwap swap, RosterTeam team, RosterBlocks blocks) {
        List<UUID> people =
                swap.targetId() == null ? List.of(swap.requesterId()) : List.of(swap.requesterId(), swap.targetId());
        for (UUID person : people) {
            if (board.member(person).isEmpty() || !team.memberIds().contains(person)) {
                return Optional.of(ClosedReason.MEMBER_LEFT);
            }
        }
        if (swap.targetId() != null && blocks.between(swap.requesterId(), swap.targetId())) {
            return Optional.of(ClosedReason.PAIR_BLOCKED);
        }
        return fits(board, swap) ? Optional.empty() : Optional.of(ClosedReason.CELLS_CHANGED);
    }

    /**
     * 걸린 칸이 게시본에 그대로 있고 들어올 자리가 비어 있다. 넘기기·대신할 사람 찾기의 상대는 그날 쉰다. 아직 아무도 맡지 않은 대신할 사람 찾기는 내
     * 칸만 본다 — 물은 사람 하나가 맡을 수 없게 된 것은 요청을 닫을 까닭이 아니다.
     */
    static boolean fits(Board board, RosterSwap swap) {
        boolean cellsAsBefore =
                swap.cells().stream().allMatch(cell -> board.cells().stream().anyMatch(cell::matches));
        if (!cellsAsBefore) {
            return false;
        }
        if (swap.targetId() == null) {
            return true;
        }
        if (board.member(swap.requesterId()).isEmpty()
                || board.member(swap.targetId()).isEmpty()) {
            return false;
        }
        CellChange change = swap.change(board.published());
        Set<CellKey> leaving =
                change.removed().stream().map(RosterAssignment::key).collect(Collectors.toSet());
        boolean roomFree = change.added().stream()
                .allMatch(added -> leaving.contains(added.key())
                        || board.cells().stream().noneMatch(cell -> cell.key().equals(added.key())));
        if (!roomFree) {
            return false;
        }
        SwapCell from = swap.fromCell();
        return swap.kind() == SwapKind.SWAP
                || !board.worksOn(board.member(swap.targetId()).orElseThrow().memberId(), from.date());
    }

    /**
     * 요청 줄을 보는 자리(근무 바꾸기 서버 설계 7절 "보는 범위"). 요청한 사람·상대·모임장, 그리고 대신할 사람 찾기의 물은 사람 — 맡은 사람이 생기기
     * 전까지만 자기 초대를 본다. 맡은 사람이 생긴 뒤의 다른 물은 사람은 {@link #PASSED_OVER}("다른 멤버가 맡았어요"). 요청한 사람과 차단 관계가 된
     * 물은 사람은 자리가 없다(까닭은 말하지 않는다).
     */
    enum Seat {
        REQUESTER,
        COUNTERPART,
        OWNER,
        INVITEE,
        PASSED_OVER
    }

    /** @return 자리가 없으면 비어 있다 — 없는 것과 같다(404) */
    static Optional<Seat> seatOf(
            RosterSwap swap, UUID userId, boolean owner, List<SwapInvitee> invitees, RosterBlocks blocks) {
        if (userId.equals(swap.requesterId())) {
            return Optional.of(Seat.REQUESTER);
        }
        if (userId.equals(swap.targetId())) {
            return Optional.of(Seat.COUNTERPART);
        }
        if (owner) {
            return Optional.of(Seat.OWNER);
        }
        boolean invited = swap.kind() == SwapKind.OPEN_CALL
                && invitees.stream().anyMatch(invitee -> invitee.userId().equals(userId))
                && !blocks.between(swap.requesterId(), userId);
        if (!invited) {
            return Optional.empty();
        }
        return Optional.of(swap.targetId() == null ? Seat.INVITEE : Seat.PASSED_OVER);
    }

    /**
     * 물은 사람이 지금도 맡을 수 있는 사람인가 — 지금 근무할 멤버이고 모임 멤버이며 요청한 사람과 차단 관계가 아니다. "모두 어려워요"를 셀 때 이것이
     * 아닌 사람은 기다리지 않는다.
     */
    static boolean invitable(Board board, RosterTeam team, RosterBlocks blocks, UUID requesterId, UUID userId) {
        return board.member(userId).isPresent()
                && team.memberIds().contains(userId)
                && !blocks.between(requesterId, userId);
    }
}
