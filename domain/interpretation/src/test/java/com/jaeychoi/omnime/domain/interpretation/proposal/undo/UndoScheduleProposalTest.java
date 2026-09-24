package com.jaeychoi.omnime.domain.interpretation.proposal.undo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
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
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyRevertedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotUndoableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalUndoExpiredException;

/** 제안으로 지운 일정 되돌리기. 사본으로 새로 만들고, 기한 안에서 한 번만 된다. */
class UndoScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryCancelledScheduleArchive archive = new InMemoryCancelledScheduleArchive();
    private final UndoScheduleProposal undo = new UndoScheduleProposal(proposals, archive, CLOCK);

    @Test
    void restoresEveryDeletedScheduleAndMarksTheProposalReverted() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(appliedCancel(NOW.plus(Duration.ofDays(7)), first, second));

        List<UUID> restored = undo.undo(USER_ID, proposal.id());

        assertThat(restored).hasSize(2).doesNotContain(first, second);
        assertThat(archive.restored()).extracting(CancelledSchedule::scheduleId).containsExactly(first, second);
        ScheduleProposal stored =
                proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
        assertThat(stored.status()).isEqualTo(ProposalStatus.REVERTED);
        assertThat(stored.undo().revertedAt()).isEqualTo(NOW);
    }

    @Test
    void refusesOnceTheWindowHasPassed() {
        ScheduleProposal proposal = proposals.save(appliedCancel(NOW.minusSeconds(1), UUID.randomUUID()));

        assertThatThrownBy(() -> undo.undo(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalUndoExpiredException.class);
        assertThat(archive.restored()).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    /** 두 번 되돌리면 같은 일정이 두 벌 생긴다. */
    @Test
    void refusesToUndoTwice() {
        ScheduleProposal proposal = proposals.save(appliedCancel(NOW.plus(Duration.ofDays(7)), UUID.randomUUID()));
        undo.undo(USER_ID, proposal.id());

        assertThatThrownBy(() -> undo.undo(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalAlreadyRevertedException.class);
        assertThat(archive.restored()).hasSize(1);
    }

    @Test
    void refusesAProposalThatIsNotAnAppliedCancel() {
        ScheduleProposal waiting = proposals.save(proposal(ProposalType.CANCEL, ProposalStatus.PENDING)
                .withUndo(UndoRecord.of(
                        List.of(new CancelledSchedule(UUID.randomUUID(), "copy")), NOW.plus(Duration.ofDays(1)))));
        ScheduleProposal update = proposals.save(proposal(ProposalType.UPDATE, ProposalStatus.ACCEPTED));
        ScheduleProposal appliedBeforeCopies = proposals.save(proposal(ProposalType.CANCEL, ProposalStatus.ACCEPTED));

        assertThatThrownBy(() -> undo.undo(USER_ID, waiting.id()))
                .isInstanceOf(ScheduleProposalNotUndoableException.class);
        assertThatThrownBy(() -> undo.undo(USER_ID, update.id()))
                .isInstanceOf(ScheduleProposalNotUndoableException.class);
        assertThatThrownBy(() -> undo.undo(USER_ID, appliedBeforeCopies.id()))
                .as("사본을 남기기 전에 반영한 취소")
                .isInstanceOf(ScheduleProposalNotUndoableException.class);
    }

    @Test
    void hidesAnotherUsersProposal() {
        ScheduleProposal proposal = proposals.save(appliedCancel(NOW.plus(Duration.ofDays(7)), UUID.randomUUID()));

        assertThatThrownBy(() -> undo.undo(UUID.randomUUID(), proposal.id()))
                .isInstanceOf(ScheduleProposalNotFoundException.class);
    }

    /** 하나도 못 되살렸으면 되돌린 것이 아니다. 상태를 돌려놓아 다시 누를 수 있게 한다. */
    @Test
    void reopensTheUndoWhenNothingCouldBeRestored() {
        ScheduleProposal proposal = proposals.save(appliedCancel(NOW.plus(Duration.ofDays(7)), UUID.randomUUID()));
        archive.failNext(1);

        assertThatThrownBy(() -> undo.undo(USER_ID, proposal.id())).isInstanceOf(IllegalStateException.class);

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(undo.undo(USER_ID, proposal.id())).hasSize(1);
    }

    /** 하나라도 되살렸으면 되돌린 것이다. 상태를 돌려놓으면 다시 눌렀을 때 그 일정이 두 벌이 된다. */
    @Test
    void staysRevertedWhenSomeWereRestored() {
        ScheduleProposal proposal =
                proposals.save(appliedCancel(NOW.plus(Duration.ofDays(7)), UUID.randomUUID(), UUID.randomUUID()));
        CancelledScheduleArchive secondFails = new CancelledScheduleArchive() {
            private int calls;

            @Override
            public CancelledSchedule copyOf(UUID userId, UUID scheduleId) {
                throw new AssertionError("되돌리기는 사본을 뜨지 않는다");
            }

            @Override
            public UUID restore(UUID userId, CancelledSchedule cancelled) {
                if (++calls == 2) {
                    throw new IllegalStateException("second failed");
                }
                return UUID.randomUUID();
            }
        };

        List<UUID> restored = new UndoScheduleProposal(proposals, secondFails, CLOCK).undo(USER_ID, proposal.id());

        assertThat(restored).hasSize(1);
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REVERTED);
    }

    private static ScheduleProposal appliedCancel(Instant undoableUntil, UUID... deleted) {
        return proposal(ProposalType.CANCEL, ProposalStatus.ACCEPTED)
                .withUndo(UndoRecord.of(
                        Arrays.stream(deleted)
                                .map(id -> new CancelledSchedule(id, "copy:" + id))
                                .toList(),
                        undoableUntil));
    }

    private static ScheduleProposal proposal(ProposalType type, ProposalStatus status) {
        return new ScheduleProposal(
                UUID.randomUUID(),
                USER_ID,
                null,
                type,
                List.of(),
                List.of(),
                status,
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "워크샵 취소",
                List.of(),
                new ScheduleDraft(
                        "워크샵", null, null, null, null, null, null, "강남", null, null, null, null, null, null, null),
                List.of(),
                InterpretationTrace.unknown());
    }
}
