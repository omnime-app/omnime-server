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
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalUndoExpiredException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 제안으로 지운 일정을 되돌린다. 지운 일정의 지움 표시를 지워 <b>같은 id로</b> 되살리고("이번 회차만"이면 그 회차를 돌려놓고) 제안을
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
    private final Clock clock;

    /** 되살린 일정의 id들 — 지운 그 id다. 지운 순서 그대로다. */
    public List<UUID> undo(UUID userId, UUID proposalId) {
        ScheduleProposal proposal = proposals
                .findByIdAndUserId(proposalId, userId)
                .orElseThrow(() -> new ScheduleProposalNotFoundException(proposalId));
        if (proposal.status() == ProposalStatus.REVERTED) {
            throw new ScheduleProposalAlreadyRevertedException(proposalId);
        }
        if (proposal.type() != ProposalType.CANCEL
                || proposal.status() != ProposalStatus.ACCEPTED
                || !proposal.undo().hasCopies()) {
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
}
