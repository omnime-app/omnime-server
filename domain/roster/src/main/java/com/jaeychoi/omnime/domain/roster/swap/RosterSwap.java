package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterAssignment;
import com.jaeychoi.omnime.domain.roster.RosterMember;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.check.CellChange;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 근무 바꾸기 요청 하나(근무 바꾸기 서버 설계 1·2절, roster_swaps). 걸린 칸은 바꾸기 전 값으로 함께 든다({@link #cells}).
 *
 * <p><b>만들 때의 규칙을 제 줄에 적어 둔다</b>(W2) — 모임장 승인 여부({@link #ownerApproval})와 마감({@link #deadline}). 근무 규칙의 "근무
 * 바꾸기" 묶음을 고쳐도 열린 요청은 그대로다.
 *
 * <p>사람(요청한 사람·상대·결정한 모임장)은 회원 번호다 — 알림·차단·보는 범위가 모두 회원의 일이다. 걸린 칸({@link SwapCell})만 근무표의
 * 칸처럼 근무 멤버 번호다.
 *
 * @param targetId 맞교환·넘기기의 상대. 대신할 사람 찾기는 맡은 사람이 생기기 전까지 비어 있다
 * @param message 하고 싶은 말. 없으면 비어 있다. 저장할 때 잠근다
 * @param deadline 걸린 칸 중 가장 이른 근무 시작 − 바꿀 수 있는 때(근무표 시간대)
 * @param ownerApproval 상대가 수락한 뒤 모임장이 승인해야 바뀐다
 * @param forced 모임장이 조건을 어기는 것을 알고 승인했다(Q3)
 * @param acceptedAt 상대가 수락한 때
 * @param decidedBy 승인·거절한 모임장
 * @param appliedRevision 반영된 게시 revision
 * @param draftKept 반영할 때 모임장의 초안에서 같은 칸을 이미 다르게 고쳐 초안을 그대로 뒀다(W1)
 * @param closedReason 닫힌 까닭 — STALE에만 있다. 기록이다(앱에 내보내지 않는다 — 차단이 드러나지 않게)
 * @param ownerAlertedAt 대신할 사람 찾기에서 아무도 맡지 않아 요청한 사람이 모임장에게 알린 때 — 한 요청에 한 번뿐이다
 */
public record RosterSwap(
        UUID id,
        UUID rosterId,
        SwapKind kind,
        UUID requesterId,
        UUID targetId,
        SwapStatus status,
        String message,
        Instant deadline,
        boolean ownerApproval,
        boolean forced,
        Instant acceptedAt,
        UUID decidedBy,
        Instant decidedAt,
        Integer appliedRevision,
        boolean draftKept,
        ClosedReason closedReason,
        Instant ownerAlertedAt,
        Instant createdAt,
        Instant updatedAt,
        List<SwapCell> cells) {

    public static final int MAX_MESSAGE_LENGTH = 200;

    /** STALE로 닫힌 까닭. */
    public enum ClosedReason {
        /** 걸린 칸이 게시된 근무표에서 바뀌었다. */
        CELLS_CHANGED,
        /** 두 사람 중 하나가 근무표에서 빠졌거나 모임을 떠났다. */
        MEMBER_LEFT,
        /** 두 사람이 차단 관계가 됐다. */
        PAIR_BLOCKED,
        /** 근무표를 지웠다. */
        ROSTER_DELETED
    }

    public RosterSwap {
        cells = List.copyOf(cells);
    }

    public static RosterSwap create(
            UUID rosterId,
            SwapKind kind,
            UUID requesterId,
            UUID targetId,
            String message,
            Instant deadline,
            boolean ownerApproval,
            List<SwapCell> cells,
            Instant now) {
        return new RosterSwap(
                UuidV7.generate(),
                rosterId,
                kind,
                requesterId,
                targetId,
                SwapStatus.PENDING_ACCEPT,
                message,
                deadline,
                ownerApproval,
                false,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                now,
                now,
                cells);
    }

    public boolean involves(UUID userId) {
        return userId.equals(requesterId) || userId.equals(targetId);
    }

    /** 대신할 사람 찾기에서 아직 아무도 맡지 않았다 — 물은 사람들의 답을 기다린다. */
    public boolean awaitingTaker() {
        return kind == SwapKind.OPEN_CALL && targetId == null;
    }

    /**
     * 이 사람의 답을 기다리는가("나에게 온 근무 바꾸기", 기획 2026-10-30 Q3) — 수락을 기다리는 요청의 상대이거나, 아직 아무도 맡지 않은 대신할 사람
     * 찾기에서 물은 사람인데 아직 "어려워요"라고 하지 않았다. 요청한 사람과 차단 관계가 된 물은 사람은 부르는 쪽이 뺀다.
     *
     * @param invitees 이 요청의 물은 사람(대신할 사람 찾기가 아니면 비어 있다)
     */
    public boolean awaitsAnswerFrom(UUID userId, List<SwapInvitee> invitees) {
        if (status != SwapStatus.PENDING_ACCEPT || userId.equals(requesterId)) {
            return false;
        }
        if (userId.equals(targetId)) {
            return true;
        }
        return awaitingTaker()
                && invitees.stream().anyMatch(invitee -> invitee.userId().equals(userId) && !invitee.declined());
    }

    /** 그 사람의 상대 — 요청한 사람에게는 상대, 상대에게는 요청한 사람. 걸리지 않은 사람이면 비어 있다. */
    public Optional<UUID> counterpartOf(UUID userId) {
        if (userId.equals(requesterId)) {
            return Optional.ofNullable(targetId);
        }
        return userId.equals(targetId) ? Optional.of(requesterId) : Optional.empty();
    }

    /**
     * 걸린 칸의 주인(회원 번호) — 요청한 사람의 칸(FROM)이면 요청한 사람, 상대의 칸(TO)이면 상대. 칸은 근무 멤버 번호로 들지만 응답·알림은 이
     * 회원 번호로 사람을 가리킨다. 요청한 사람이 파기됐으면 비어 있다(그 칸도 함께 지워졌다).
     */
    public UUID ownerOf(SwapCell cell) {
        return cell.side() == SwapCell.Side.FROM ? requesterId : targetId;
    }

    public SwapCell fromCell() {
        return cells.stream()
                .filter(cell -> cell.side() == SwapCell.Side.FROM)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("a swap has a FROM cell"));
    }

    public Optional<SwapCell> toCell() {
        return cells.stream().filter(cell -> cell.side() == SwapCell.Side.TO).findFirst();
    }

    /**
     * 게시된 칸에 얹을 바꿈 — 맞교환은 두 칸을 서로, 넘기기·대신할 사람 찾기는 내 칸을 상대에게({@link #changeOf}). 대신할 사람 찾기는 맡은 사람이
     * 생긴 뒤에만 있다. 요청의 두 사람은 회원 번호라 칸에 넣을 근무 멤버 번호는 {@code roster}의 멤버 줄로 찾는다.
     *
     * @param roster 이 요청의 근무표(멤버 줄이 든 것)
     * @throws IllegalStateException 맡은 사람이 없거나 두 사람 중 하나가 그 근무표의 멤버가 아니다 — 부르는 쪽이 먼저 막는다
     */
    public CellChange change(RosterSnapshot roster) {
        if (targetId == null) {
            throw new IllegalStateException("roster swap " + id + " has no counterpart yet");
        }
        return changeOf(memberOf(roster, requesterId), memberOf(roster, targetId), fromCell(), toCell().orElse(null));
    }

    private UUID memberOf(RosterSnapshot roster, UUID userId) {
        return roster.memberOf(userId)
                .map(RosterMember::memberId)
                .orElseThrow(
                        () -> new IllegalStateException("roster swap " + id + " names someone outside the roster"));
    }

    /**
     * 요청한 사람의 칸 {@code from}을 상대에게, 맞교환이면 상대의 칸 {@code to}를 요청한 사람에게 — 칸의 근무와 포지션이 함께 옮겨 간다(Q5).
     * 들어오는 칸은 직접 고친 칸(MANUAL)이다. 사람은 근무 멤버 번호다.
     *
     * @param requesterMemberId 요청한 사람의 근무 멤버 번호
     * @param targetMemberId 상대의 근무 멤버 번호
     * @param to 넘기기면 비어 있다
     */
    public static CellChange changeOf(UUID requesterMemberId, UUID targetMemberId, SwapCell from, SwapCell to) {
        List<RosterAssignment> removed = new ArrayList<>();
        List<RosterAssignment> added = new ArrayList<>();
        removed.add(RosterAssignment.manual(from.memberId(), from.date(), from.shiftId(), from.positionId()));
        added.add(RosterAssignment.manual(targetMemberId, from.date(), from.shiftId(), from.positionId()));
        if (to != null) {
            removed.add(RosterAssignment.manual(to.memberId(), to.date(), to.shiftId(), to.positionId()));
            added.add(RosterAssignment.manual(requesterMemberId, to.date(), to.shiftId(), to.positionId()));
        }
        return new CellChange(removed, added);
    }

    /**
     * 대신할 사람 찾기를 {@code takerId}가 맡았다 — 상대가 정해진다. 상태는 그대로이고 뒤따르는 수락({@link #accepted})이 바꾼다. 맡기 전에 그
     * 사람으로 바꾼 뒤 모양을 셀 때도 쓴다.
     */
    public RosterSwap takenBy(UUID takerId, Instant now) {
        return new RosterSwap(
                id,
                rosterId,
                kind,
                requesterId,
                takerId,
                status,
                message,
                deadline,
                ownerApproval,
                forced,
                acceptedAt,
                decidedBy,
                decidedAt,
                appliedRevision,
                draftKept,
                closedReason,
                ownerAlertedAt,
                createdAt,
                now,
                cells);
    }

    /** 요청한 사람이 모임장에게 알렸다. */
    public RosterSwap ownerAlerted(Instant now) {
        return new RosterSwap(
                id,
                rosterId,
                kind,
                requesterId,
                targetId,
                status,
                message,
                deadline,
                ownerApproval,
                forced,
                acceptedAt,
                decidedBy,
                decidedAt,
                appliedRevision,
                draftKept,
                closedReason,
                now,
                createdAt,
                now,
                cells);
    }

    public RosterSwap accepted(SwapStatus next, Instant now) {
        return with(next, forced, now, decidedBy, decidedAt, appliedRevision, draftKept, closedReason, now);
    }

    /** 모임장이 승인·거절했다. */
    public RosterSwap decided(SwapStatus next, UUID ownerId, boolean force, Instant now) {
        return with(next, force, acceptedAt, ownerId, now, appliedRevision, draftKept, closedReason, now);
    }

    public RosterSwap applied(int revision, boolean kept, Instant now) {
        return with(SwapStatus.APPLIED, forced, acceptedAt, decidedBy, decidedAt, revision, kept, closedReason, now);
    }

    public RosterSwap closed(SwapStatus next, ClosedReason reason, Instant now) {
        return with(next, forced, acceptedAt, decidedBy, decidedAt, appliedRevision, draftKept, reason, now);
    }

    private RosterSwap with(
            SwapStatus next,
            boolean force,
            Instant accepted,
            UUID decider,
            Instant decided,
            Integer revision,
            boolean kept,
            ClosedReason reason,
            Instant now) {
        return new RosterSwap(
                id,
                rosterId,
                kind,
                requesterId,
                targetId,
                next,
                message,
                deadline,
                ownerApproval,
                force,
                accepted,
                decider,
                decided,
                revision,
                kept,
                reason,
                ownerAlertedAt,
                createdAt,
                now,
                cells);
    }
}
