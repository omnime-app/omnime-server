package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AcceptScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ScheduleProposal> created = new ArrayList<>();
    private final ConfirmedScheduleCreator schedules = proposal -> {
        created.add(proposal);
        return UUID.randomUUID();
    };
    private final AcceptScheduleProposal acceptScheduleProposal = new AcceptScheduleProposal(proposals, schedules);
    private final RejectScheduleProposal rejectScheduleProposal = new RejectScheduleProposal(proposals);

    @Test
    void acceptingCreatesAScheduleAndMarksTheProposalAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        UUID scheduleId = acceptScheduleProposal.accept(USER_ID, proposal.id());

        assertThat(scheduleId).isNotNull();
        assertThat(created).hasSize(1);
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    @Test
    void acceptingTwiceFailsAndDoesNotCreateASecondSchedule() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        acceptScheduleProposal.accept(USER_ID, proposal.id());

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).hasSize(1);
    }

    @Test
    void anAlreadyRejectedProposalCannotBeAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        rejectScheduleProposal.reject(USER_ID, proposal.id());

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).isEmpty();
    }

    @Test
    void anotherUsersProposalIsReportedAsNotFound() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(UUID.randomUUID(), proposal.id()))
                .isInstanceOf(ScheduleProposalNotFoundException.class);
        assertThat(created).isEmpty();
    }

    @Test
    void rejectingMarksTheProposalRejectedWithoutCreatingASchedule() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        rejectScheduleProposal.reject(USER_ID, proposal.id());

        assertThat(created).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REJECTED);
    }

    private static ScheduleProposal pending(OffsetDateTime startAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", startAt, startAt == null ? null : startAt.plusHours(1), false, "강남", null, null);
        return ScheduleProposal.pending(USER_ID, ProposalType.CREATE, 0.92, "내일 3시에 강남에서 미팅", draft);
    }
}
