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

        Optional<RosterMember> member(UUID userId) {
            return published.members().stream()
                    .filter(member -> member.userId().equals(userId) && !member.left())
                    .findFirst();
        }

        Optional<RosterAssignment> cell(UUID userId, LocalDate date, String shiftId) {
            CellKey key = new CellKey(userId, date, shiftId);
            return cells().stream().filter(cell -> cell.key().equals(key)).findFirst();
        }

        boolean worksOn(UUID userId, LocalDate date) {
            return cells().stream()
                    .anyMatch(
                            cell -> cell.userId().equals(userId) && cell.date().equals(date));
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
        for (UUID person : List.of(swap.requesterId(), swap.targetId())) {
            if (board.member(person).isEmpty() || !team.memberIds().contains(person)) {
                return Optional.of(ClosedReason.MEMBER_LEFT);
            }
        }
        if (blocks.between(swap.requesterId(), swap.targetId())) {
            return Optional.of(ClosedReason.PAIR_BLOCKED);
        }
        return fits(board, swap) ? Optional.empty() : Optional.of(ClosedReason.CELLS_CHANGED);
    }

    /** 걸린 칸이 게시본에 그대로 있고 들어올 자리가 비어 있다. 넘기기 상대는 그날 쉰다. */
    static boolean fits(Board board, RosterSwap swap) {
        boolean cellsAsBefore =
                swap.cells().stream().allMatch(cell -> board.cells().stream().anyMatch(cell::matches));
        if (!cellsAsBefore) {
            return false;
        }
        CellChange change = swap.change();
        Set<CellKey> leaving =
                change.removed().stream().map(RosterAssignment::key).collect(Collectors.toSet());
        boolean roomFree = change.added().stream()
                .allMatch(added -> leaving.contains(added.key())
                        || board.cells().stream().noneMatch(cell -> cell.key().equals(added.key())));
        if (!roomFree) {
            return false;
        }
        SwapCell from = swap.fromCell();
        return swap.kind() != SwapKind.GIVE || !board.worksOn(swap.targetId(), from.date());
    }
}
