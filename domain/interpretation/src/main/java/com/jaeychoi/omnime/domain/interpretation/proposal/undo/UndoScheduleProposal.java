package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposalRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyRevertedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotUndoableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepsChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalUndoExpiredException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 제안으로 지운 일정과 고친 하위 작업을 되돌린다.
 *
 * <p><b>하위 작업</b>(2026-10-29): 고치기 직전 목록({@code stepsBefore})으로 돌려놓는다. 그 뒤에 누가 그 일정의 하위 작업을 또 고쳤으면(줄·순서·
 * 체크, 반복 일정이면 어느 회차의 체크든) 되돌리지 않는다({@link ScheduleProposalStepsChangedException}) — 되돌리면 그 수정이 사라진다.
 * 견주기와 돌려놓기는 {@link EditedSteps}가 그 일정을 잠근 채로 한다.
 *
 * <p><b>지운 일정</b>: 지운 일정의 지움 표시를 지워 <b>같은 id로</b> 되살리고("이번 회차만"이면 그 회차를 돌려놓고) 제안을
 * {@code REVERTED}로 옮긴다.
 *
 * <p>수동 수락이든 자동 반영이든 같다 — 둘 다 지우기 직전에 기록을 남긴다. 기한은 반영할 때 정해 둔
 * {@link UndoRecord#undoableUntil}이다(되살리기는 기한 없이도 되지만, 앱의 [되돌리기]가 보여 준 약속이 이것이다).
 *
 * <p><b>상태를 먼저 뒤집는다.</b> 수락과 같은 까닭이다 — 두 기기에서 동시에 누르면 둘 다 "아직 반영된 상태"를 읽고 같은 회차
 * 예외를 두 번 돌려놓는다. 조건부 UPDATE에서 이긴 요청 하나만 되살린다. 되살리기가 하나도 안 되면 상태를 되돌리고 실패를 올린다.
 */
@Slf4j
@RequiredArgsConstructor
public class UndoScheduleProposal {

    private final ScheduleProposalRepository proposals;
    private final CancelledSchedules cancelled;
    private final EditedSteps editedSteps;
    private final Clock clock;

    /** 하위 작업 되돌리기를 모르는 조립(시험). */
    public UndoScheduleProposal(ScheduleProposalRepository proposals, CancelledSchedules cancelled, Clock clock) {
        this(proposals, cancelled, EditedSteps.NONE, clock);
    }

    /** 되돌리기가 손댄 일정의 id들. 지운 일정이면 되살린 그 id(지운 순서 그대로), 하위 작업이면 고친 일정 하나다. */
    public List<UUID> undo(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (proposal.status() == ProposalStatus.REVERTED) {
            throw new ScheduleProposalAlreadyRevertedException(proposalId);
        }
        if (!undoable(proposal)) {
            throw new ScheduleProposalNotUndoableException(proposalId);
        }
        Instant now = clock.instant();
        if (proposal.undo().expiredAt(now)) {
            throw new ScheduleProposalUndoExpiredException(
                    proposalId, proposal.undo().undoableUntil());
        }
        if (!proposals.compareAndSetStatus(proposalId, userId, ProposalStatus.ACCEPTED, ProposalStatus.REVERTED)) {
            throw new ScheduleProposalAlreadyRevertedException(proposalId);
        }
        if (proposal.type().touchesSteps()) {
            return List.of(restoreSteps(userId, proposal, now));
        }

        List<UUID> restored = new ArrayList<>();
        try {
            for (CancelledSchedule one : proposal.undo().cancelled()) {
                restored.add(cancelled.restore(userId, one));
            }
        } catch (RuntimeException e) {
            // 하나라도 되살렸으면 되돌린 것이다 — 상태를 돌려놓으면 다시 눌렀을 때 되살린 회차를 또 돌려놓는다.
            if (restored.isEmpty()) {
                proposals.compareAndSetStatus(proposalId, userId, ProposalStatus.REVERTED, ProposalStatus.ACCEPTED);
                throw e;
            }
            log.warn(
                    "undo of proposal {} restored {} of {} schedules: {}",
                    proposalId,
                    restored.size(),
                    proposal.undo().cancelled().size(),
                    e.toString());
        }
        proposals.save(proposal.reverted(now));
        return List.copyOf(restored);
    }

    /**
     * 되돌릴 수 있는 제안인가 — 반영된 취소에 지운 일정의 기록이 있거나, 반영된 하위 작업 고치기에 고친 뒤 모습이 있다. 응답의
     * {@code undoableUntil}도 이 판정을 따른다. 기한과 "그 뒤에 바뀌었는가"는 보지 않는다.
     */
    public static boolean undoable(ScheduleProposal proposal) {
        if (proposal.status() != ProposalStatus.ACCEPTED) {
            return false;
        }
        if (proposal.type() == ProposalType.CANCEL) {
            return proposal.undo().hasCopies();
        }
        return proposal.type().touchesSteps() && proposal.undo().hasSteps();
    }

    /** 하위 작업을 고치기 전으로. 그 뒤에 바뀌었거나 돌려놓지 못하면 상태를 되돌리고 실패를 올린다 — 한 번에 하나라 반쯤 된 것이 없다. */
    private UUID restoreSteps(UUID userId, ScheduleProposal proposal, Instant now) {
        StepsUndo record = proposal.undo().steps();
        try {
            editedSteps.restore(userId, record, proposal.stepsBefore());
        } catch (RuntimeException e) {
            proposals.compareAndSetStatus(proposal.id(), userId, ProposalStatus.REVERTED, ProposalStatus.ACCEPTED);
            throw e;
        }
        proposals.save(proposal.reverted(now));
        return record.scheduleId();
    }
}
