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
    private final ConfirmedScheduleCreator schedules = (proposal, choices) -> {
        created.add(new ConfirmedSchedule(proposal, choices));
        return UUID.randomUUID();
    };

    /** 사용자 소유가 아닌 카테고리를 거절하는 확인. 실제 판정은 {@code app:api}의 구현이 한다. */
    private final ScheduleCategoryChecker categories = (userId, categoryId) -> {
        if (!USER_ID.equals(userId) || !OWNED_CATEGORY_ID.equals(categoryId)) {
            throw new NotThisUsersCategoryException(categoryId);
        }
    };

    private final List<UUID> updated = new ArrayList<>();
    private final List<UUID> cancelled = new ArrayList<>();
    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal) {
            updated.add(proposal.targetScheduleId());
            return proposal.targetScheduleId();
        }

        @Override
        public UUID cancel(ScheduleProposal proposal) {
            cancelled.add(proposal.targetScheduleId());
            return proposal.targetScheduleId();
        }
    };

    private final AcceptScheduleProposal acceptScheduleProposal =
            new AcceptScheduleProposal(proposals, categories, schedules, mutations);
    private final RejectScheduleProposal rejectScheduleProposal = new RejectScheduleProposal(proposals);

    @Test
    void acceptingCreatesAScheduleAndMarksTheProposalAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        UUID scheduleId = acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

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

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(created)
                .singleElement()
                .extracting(created -> created.choices().categoryId())
                .isNull();
    }

    @Test
    void acceptingWithACategoryPutsTheScheduleInThatCategory() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofCategory(OWNED_CATEGORY_ID));

        assertThat(created)
                .singleElement()
                .extracting(created -> created.choices().categoryId())
                .isEqualTo(OWNED_CATEGORY_ID);
    }

    /**
     * 쓸 수 없는 카테고리로 수락하면 일정도 없고 제안도 그대로다. 상태만 ACCEPTED로 굳으면 사용자는
     * 일정도 없는 제안을 다시 수락할 수 없다.
     */
    @Test
    void aRejectedCategoryCreatesNoScheduleAndLeavesTheProposalPending() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofCategory(UUID.randomUUID())))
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
        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).hasSize(1);
    }

    @Test
    void anAlreadyRejectedProposalCannotBeAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        rejectScheduleProposal.reject(USER_ID, proposal.id());

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThat(created).isEmpty();
    }

    @Test
    void anotherUsersProposalIsReportedAsNotFound() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() ->
                        acceptScheduleProposal.accept(UUID.randomUUID(), proposal.id(), ScheduleAcceptChoices.none()))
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

    /** 미리 알림은 AI가 알 수 없는 값이라 수락 시점에 고른 것이 그대로 확정 일정으로 간다. */
    @Test
    void acceptingCarriesTheChosenRemindersToTheSchedule() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        acceptScheduleProposal.accept(
                USER_ID, proposal.id(), new ScheduleAcceptChoices(OWNED_CATEGORY_ID, List.of(0, 30), null));

        assertThat(created)
                .singleElement()
                .extracting(created -> created.choices().reminderMinutesBeforeList())
                .isEqualTo(List.of(0, 30));
    }

    /** 알림을 고르지 않은 수락은 알림 없는 일정이 된다. 서버가 기본값을 끼워 넣지 않는다. */
    @Test
    void acceptingWithoutRemindersLeavesTheScheduleSilent() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(created)
                .singleElement()
                .extracting(created -> created.choices().reminderMinutesBeforeList())
                .isEqualTo(List.of());
    }

    /**
     * 변경·취소는 확정 경로가 없다. 막지 않으면 확정 경로가 생성 하나뿐이라 "4시로 변경"이 4시 회의를
     * <b>새로 만들고</b> 3시 회의를 그대로 남긴다. 제안은 PENDING으로 남아야 대상을 찾을 수 있게 된
     * 뒤에 다시 수락할 수 있다.
     */
    @Test
    void refusesToConfirmAProposalWhoseTargetScheduleIsUnknown() {
        ScheduleProposal update = proposals.save(pendingOf(ProposalType.UPDATE, null));
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, null));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, update.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(ScheduleProposalTargetUnknownException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, cancel.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(ScheduleProposalTargetUnknownException.class);

        assertThat(created).as("일정이 하나도 만들어지지 않는다").isEmpty();
        assertThat(updated).isEmpty();
        assertThat(cancelled).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("다시 수락할 수 있도록 대기 상태로 남는다")
                .hasSize(2);
    }

    /** 대상이 있으면 생성 경로가 아니라 반영 경로로 간다. 여기가 갈리지 않으면 변경이 새 일정이 된다. */
    @Test
    void appliesAMutationToTheScheduleItPointsAtInsteadOfCreatingOne() {
        UUID targetId = UUID.randomUUID();
        ScheduleProposal update = proposals.save(pendingOf(ProposalType.UPDATE, targetId));
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, targetId));

        assertThat(acceptScheduleProposal.accept(USER_ID, update.id(), ScheduleAcceptChoices.none()))
                .isEqualTo(targetId);
        assertThat(acceptScheduleProposal.accept(USER_ID, cancel.id(), ScheduleAcceptChoices.none()))
                .isEqualTo(targetId);

        assertThat(updated).containsExactly(targetId);
        assertThat(cancelled).containsExactly(targetId);
        assertThat(created).as("변경·취소는 일정을 새로 만들지 않는다").isEmpty();
    }

    /** 서버가 하나를 정하지 못했을 때 사용자가 고른 대상으로 반영한다. */
    @Test
    void appliesTheTargetTheUserPickedFromTheCandidates() {
        UUID picked = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.UPDATE, null, List.of(other, picked)));

        UUID result = acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTarget(picked));

        assertThat(result).isEqualTo(picked);
        assertThat(updated).containsExactly(picked);
    }

    /**
     * 후보는 이미 이 사용자의 일정만으로 추려져 있다. 그 밖의 id를 받아 주면 남의 일정 id를 실어 보내
     * 그 일정을 지우게 만들 수 있다.
     */
    @Test
    void refusesATargetThatWasNeverOffered() {
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.CANCEL, null, List.of(UUID.randomUUID())));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTarget(UUID.randomUUID())))
                .isInstanceOf(ScheduleProposalTargetNotOfferedException.class);

        assertThat(cancelled).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("거절된 선택은 제안을 소진시키지 않는다")
                .hasSize(1);
    }

    private static ScheduleProposal pendingOf(ProposalType type, UUID targetScheduleId) {
        return pendingOf(type, targetScheduleId, List.of());
    }

    private static ScheduleProposal pendingOf(ProposalType type, UUID targetScheduleId, List<UUID> candidateIds) {
        ScheduleDraft draft =
                new ScheduleDraft("회의", START_AT, START_AT.plusHours(1), false, "강남", null, null, null, null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                type,
                targetScheduleId,
                candidateIds,
                targetScheduleId == null ? ProposalReviewReason.TARGET_NOT_FOUND : null,
                0.92,
                false,
                "회의 4시로 미뤄졌어요",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private static ScheduleProposal pending(OffsetDateTime startAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", startAt, startAt == null ? null : startAt.plusHours(1), false, "강남", null, null, null, null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.CREATE,
                null,
                null,
                null,
                0.92,
                false,
                "내일 3시에 강남에서 미팅",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private record ConfirmedSchedule(ScheduleProposal proposal, ScheduleAcceptChoices choices) {}

    private static final class NotThisUsersCategoryException extends DomainException {

        private NotThisUsersCategoryException(UUID categoryId) {
            super("Category not found: " + categoryId);
        }
    }
}
