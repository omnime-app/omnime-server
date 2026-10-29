package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.InMemoryScheduleProposals;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalReviewReason;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalStatus;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.interpretation.proposal.StepLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotUndoableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalStepsChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalUndoExpiredException;

/** 제안으로 고친 하위 작업 되돌리기(2026-10-29). 고치기 직전 목록으로, 그 뒤에 안 바뀌었을 때만, 기한 안에서 한 번. */
class UndoStepEditsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID SCHEDULE_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-29T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final List<StepLine> BEFORE = List.of(new StepLine("초안", true), new StepLine("검토", false));

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final RecordingSteps steps = new RecordingSteps();
    private final UndoScheduleProposal undo =
            new UndoScheduleProposal(proposals, new InMemoryCancelledSchedules(), steps, CLOCK);

    @Test
    void restoresTheListFromBeforeTheEditAndMarksTheProposalReverted() {
        ScheduleProposal proposal = proposals.save(appliedEdit(NOW.plus(Duration.ofDays(7))));

        assertThat(undo.undo(USER_ID, proposal.id())).containsExactly(SCHEDULE_ID);

        assertThat(steps.restored).containsExactly(BEFORE);
        assertThat(stored(proposal).status()).isEqualTo(ProposalStatus.REVERTED);
        assertThat(stored(proposal).undo().revertedAt()).isEqualTo(NOW);
        assertThat(UndoScheduleProposal.undoable(stored(proposal))).isFalse();
    }

    /** 그 뒤에 바뀌었으면 돌려놓지 않고 제안도 반영된 그대로다 — 앱이 다시 읽어도 같은 답이다. */
    @Test
    void refusesWhenTheStepsChangedSinceAndKeepsTheProposalApplied() {
        ScheduleProposal proposal = proposals.save(appliedEdit(NOW.plus(Duration.ofDays(7))));
        steps.changedSince = true;

        assertThatThrownBy(() -> undo.undo(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalStepsChangedException.class);

        assertThat(steps.restored).isEmpty();
        assertThat(stored(proposal).status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(UndoScheduleProposal.undoable(stored(proposal))).isTrue();
    }

    @Test
    void refusesOnceTheWindowHasPassed() {
        ScheduleProposal proposal = proposals.save(appliedEdit(NOW.minusSeconds(1)));

        assertThatThrownBy(() -> undo.undo(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalUndoExpiredException.class);
        assertThat(steps.restored).isEmpty();
    }

    @Test
    void hidesAnotherUsersProposal() {
        ScheduleProposal proposal = proposals.save(appliedEdit(NOW.plus(Duration.ofDays(7))));

        assertThatThrownBy(() -> undo.undo(UUID.randomUUID(), proposal.id()))
                .isInstanceOf(ScheduleProposalNotFoundException.class);
        assertThat(steps.restored).isEmpty();
    }

    /** 고친 뒤 모습을 남기기 전에 반영한 것(이 칸이 생기기 전)과 반영 전의 제안은 되돌릴 것이 없다. */
    @Test
    void refusesAnEditWithoutTheStateAfterIt() {
        ScheduleProposal old =
                proposals.save(stepsProposal(ProposalStatus.ACCEPTED).withStepsBefore(BEFORE));
        ScheduleProposal waiting = proposals.save(stepsProposal(ProposalStatus.PENDING));

        assertThatThrownBy(() -> undo.undo(USER_ID, old.id())).isInstanceOf(ScheduleProposalNotUndoableException.class);
        assertThatThrownBy(() -> undo.undo(USER_ID, waiting.id()))
                .isInstanceOf(ScheduleProposalNotUndoableException.class);
        assertThat(UndoScheduleProposal.undoable(old)).isFalse();
    }

    private ScheduleProposal stored(ScheduleProposal proposal) {
        return proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
    }

    private static ScheduleProposal appliedEdit(Instant undoableUntil) {
        return stepsProposal(ProposalStatus.ACCEPTED)
                .withStepsBefore(BEFORE)
                .withUndo(UndoRecord.ofSteps(new StepsUndo(SCHEDULE_ID, null, "after"), undoableUntil));
    }

    private static ScheduleProposal stepsProposal(ProposalStatus status) {
        return new ScheduleProposal(
                UUID.randomUUID(),
                USER_ID,
                null,
                ProposalType.ADD_STEPS,
                List.of(SCHEDULE_ID),
                List.of(),
                status,
                ProposalReviewReason.AUTOMATION_MODE,
                0.95,
                false,
                "보고서에 제출 추가",
                List.of(),
                ScheduleDraft.empty(),
                List.of("제출"),
                InterpretationTrace.unknown());
    }

    /** 되돌린 목록을 적어 두고, 그 뒤에 바뀌었다고 말할 수 있는 대역. */
    private static final class RecordingSteps implements EditedSteps {
        private final List<List<StepLine>> restored = new ArrayList<>();
        private boolean changedSince;

        @Override
        public Edit edit(ScheduleProposal proposal, UUID scheduleId, Runnable apply) {
            throw new AssertionError("되돌리기는 반영하지 않는다");
        }

        @Override
        public void restore(UUID userId, StepsUndo record, List<StepLine> before) {
            assertThat(record.afterState()).isEqualTo("after");
            if (changedSince) {
                throw new ScheduleProposalStepsChangedException(record.scheduleId());
            }
            restored.add(before);
        }
    }
}
