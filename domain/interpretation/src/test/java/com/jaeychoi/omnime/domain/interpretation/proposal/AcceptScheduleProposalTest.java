package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.support.common.DomainException;

class AcceptScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OWNED_CATEGORY_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<ConfirmedSchedule> created = new ArrayList<>();
    private final ConfirmedScheduleCreator schedules = (proposal, categoryId) -> {
        created.add(new ConfirmedSchedule(proposal, categoryId));
        return UUID.randomUUID();
    };

    /** 사용자 소유가 아닌 카테고리를 거절하는 확인. 실제 판정은 {@code app:api}의 구현이 한다. */
    private final ScheduleCategoryChecker categories = (userId, categoryId) -> {
        if (!USER_ID.equals(userId) || !OWNED_CATEGORY_ID.equals(categoryId)) {
            throw new NotThisUsersCategoryException(categoryId);
        }
    };

    private final AcceptScheduleProposal acceptScheduleProposal =
            new AcceptScheduleProposal(proposals, categories, schedules);
    private final RejectScheduleProposal rejectScheduleProposal = new RejectScheduleProposal(proposals);

    @Test
    void acceptingCreatesAScheduleAndMarksTheProposalAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        UUID scheduleId = acceptScheduleProposal.accept(USER_ID, proposal.id(), null);

        assertThat(scheduleId).isNotNull();
        assertThat(created).hasSize(1);
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    /** 카테고리를 고르지 않은 수락은 무카테고리 일정이 된다. 서버가 대신 골라주지 않는다. */
    @Test
    void acceptingWithoutACategoryLeavesTheScheduleUncategorized() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), null);

        assertThat(created)
                .singleElement()
                .extracting(ConfirmedSchedule::categoryId)
                .isNull();
    }

    @Test
    void acceptingWithACategoryPutsTheScheduleInThatCategory() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), OWNED_CATEGORY_ID);

        assertThat(created)
                .singleElement()
                .extracting(ConfirmedSchedule::categoryId)
                .isEqualTo(OWNED_CATEGORY_ID);
    }

    /**
     * 쓸 수 없는 카테고리로 수락하면 일정도 없고 제안도 그대로다. 상태만 ACCEPTED로 굳으면 사용자는
     * 일정도 없는 제안을 다시 수락할 수 없다.
     */
    @Test
    void aRejectedCategoryCreatesNoScheduleAndLeavesTheProposalPending() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), UUID.randomUUID()))
                .isInstanceOf(NotThisUsersCategoryException.class);

        assertThat(created).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    @Test
    void acceptingTwiceFailsAndDoesNotCreateASecondSchedule() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        acceptScheduleProposal.accept(USER_ID, proposal.id(), null);

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), null))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).hasSize(1);
    }

    @Test
    void anAlreadyRejectedProposalCannotBeAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        rejectScheduleProposal.reject(USER_ID, proposal.id());

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), null))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).isEmpty();
    }

    @Test
    void anotherUsersProposalIsReportedAsNotFound() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(UUID.randomUUID(), proposal.id(), null))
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
                "회의", startAt, startAt == null ? null : startAt.plusHours(1), false, "강남", null, null, null, null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                0.92,
                false,
                "내일 3시에 강남에서 미팅",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private record ConfirmedSchedule(ScheduleProposal proposal, UUID categoryId) {}

    private static final class NotThisUsersCategoryException extends DomainException {

        private NotThisUsersCategoryException(UUID categoryId) {
            super("Category not found: " + categoryId);
        }
    }
}
