package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalAlreadyResolvedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotEditableException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetAlreadyChosenException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetChangedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotATodoException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetNotOfferedException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleProposalTargetUnknownException;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledSchedules;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;
import com.jaeychoi.omnime.support.common.DomainException;

class AcceptScheduleProposalTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OWNED_CATEGORY_ID = UUID.randomUUID();
    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private static final java.time.Instant NOW = java.time.Instant.parse("2026-09-01T00:00:00Z");
    private static final UndoWindow UNDO_WINDOW =
            new UndoWindow(java.time.Duration.ofDays(7), java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC));

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final InMemoryCancelledSchedules cancelledArchive = new InMemoryCancelledSchedules();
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
    private final List<UUID> stepsAddedTo = new ArrayList<>();
    private final List<String> answered = new ArrayList<>();

    /** 이미 지워진 대상. 실제 어댑터는 확정 일정 조회의 "없다"를 이 예외로 바꿔 올린다. */
    private final Set<UUID> gone = new HashSet<>();

    /** 종일 일정이라 분 단위 이동을 받지 못하는 대상. 실제 어댑터가 같은 예외를 올린다. */
    private final Set<UUID> allDay = new HashSet<>();

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            requireStillThere(targetId);
            if (allDay.contains(targetId)) {
                throw new com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException(
                        targetId);
            }
            updated.add(targetId);
            return targetId;
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            requireStillThere(targetId);
            cancelled.add(targetId);
            return targetId;
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            requireStillThere(targetId);
            stepsAddedTo.add(targetId);
            return targetId;
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            requireStillThere(targetId);
            stepsAddedTo.add(targetId);
            return targetId;
        }

        @Override
        public UUID answerInvite(ScheduleProposal proposal, UUID targetId) {
            requireStillThere(targetId);
            answered.add(targetId + "=" + proposal.inviteAnswer());
            return targetId;
        }

        private void requireStillThere(UUID targetId) {
            if (gone.contains(targetId)) {
                throw new ScheduleTargetGoneException(targetId, new IllegalStateException("deleted"));
            }
        }
    };

    /** 이 사용자의 일정 중 후보 밖에서 고를 수 있는 것. 없는 id는 없는 일정이거나 남의 일정이다. */
    private final Map<UUID, ChosenTargetLookup.ChosenTarget> owned = new HashMap<>();

    private final ChosenTargetLookup chosenTargets = (userId, scheduleIds) -> {
        Map<UUID, ChosenTargetLookup.ChosenTarget> found = new HashMap<>();
        if (USER_ID.equals(userId)) {
            scheduleIds.stream().filter(owned::containsKey).forEach(id -> found.put(id, owned.get(id)));
        }
        return found;
    };

    /** 대상 일정들의 지금 시각. 없는 id는 지워진 일정이다. */
    private final Map<UUID, TargetSnapshot> currentTimes = new HashMap<>();

    private final TargetTimesLookup targetTimes = (userId, scheduleIds) -> {
        Map<UUID, TargetSnapshot> found = new HashMap<>();
        scheduleIds.stream().filter(currentTimes::containsKey).forEach(id -> found.put(id, currentTimes.get(id)));
        return found;
    };

    private final AcceptScheduleProposal acceptScheduleProposal = new AcceptScheduleProposal(
            proposals,
            categories,
            schedules,
            mutations,
            new InMemoryScheduleStepsLookup(),
            chosenTargets,
            targetTimes,
            cancelledArchive,
            UNDO_WINDOW);
    private final RejectScheduleProposal rejectScheduleProposal = new RejectScheduleProposal(proposals);

    /** 고쳐서 추가 — 만드는 것은 부른 쪽이 정하고, 제안은 그 일정의 원본으로 수락된다. */
    @Test
    void acceptingWithEditsCreatesWhatTheCallerMadeAndAcceptsTheProposal() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        UUID made = UUID.randomUUID();
        List<UUID> seen = new ArrayList<>();

        ScheduleProposalAcceptResult result = acceptScheduleProposal.acceptEdited(USER_ID, proposal.id(), accepted -> {
            seen.add(accepted.id());
            return made;
        });

        assertThat(result.appliedScheduleIds()).containsExactly(made);
        assertThat(seen).containsExactly(proposal.id());
        assertThat(created).as("제안의 초안으로는 만들지 않는다").isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(proposals.wasAcceptedEdited(proposal.id()))
                .as("운영 지표가 고쳐서 등록으로 센다")
                .isTrue();
    }

    /** 만들지 못하면 제안은 대기로 돌아간다 — 다시 고쳐서 추가하거나 그냥 추가할 수 있다. */
    @Test
    void acceptingWithEditsReopensTheProposalWhenCreatingFails() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        assertThatThrownBy(() -> acceptScheduleProposal.acceptEdited(USER_ID, proposal.id(), accepted -> {
                    throw new IllegalStateException("course out of range");
                }))
                .isInstanceOf(IllegalStateException.class);

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
        assertThat(proposals.wasAcceptedEdited(proposal.id())).isFalse();
    }

    /** 이미 끝난 제안이나 새 일정이 아닌 제안은 고쳐서 추가할 수 없다. */
    @Test
    void acceptingWithEditsRefusesResolvedOrNonCreateProposals() {
        ScheduleProposal done = proposals.save(pending(START_AT));
        rejectScheduleProposal.reject(USER_ID, done.id());
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, List.of(UUID.randomUUID())));

        assertThatThrownBy(() -> acceptScheduleProposal.acceptEdited(USER_ID, done.id(), accepted -> UUID.randomUUID()))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThatThrownBy(
                        () -> acceptScheduleProposal.acceptEdited(USER_ID, cancel.id(), accepted -> UUID.randomUUID()))
                .isInstanceOf(
                        com.jaeychoi.omnime.domain.interpretation.proposal.exception
                                .ScheduleProposalNotEditableException.class);
    }

    /**
     * 하위 작업·코스·변경 제안의 "수정하기" — 화면이 저장한 것을 부른 쪽이 대상에 적고, 제안은 고쳐서 받아들인 것으로 닫힌다. 다시 읽어도 그 표시가
     * 남는다. 제안이 말한 고치기는 따로 반영하지 않는다.
     */
    @Test
    void acceptingEditedStepsCourseOrChangeWritesThroughTheCallerAndMarksTheProposal() {
        UUID report = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        UUID trip = UUID.randomUUID();
        UUID meeting = UUID.randomUUID();
        ScheduleProposal add = proposals.save(editing(ProposalType.ADD_STEPS, List.of(report)));
        ScheduleProposal edit = proposals.save(editing(ProposalType.EDIT_STEPS, List.of(plan)));
        ScheduleProposal course = proposals.save(editing(ProposalType.EDIT_COURSE, List.of(trip)));
        ScheduleProposal change = proposals.save(pendingOf(ProposalType.UPDATE, List.of(meeting)));
        List<UUID> written = new ArrayList<>();

        ScheduleProposalAcceptResult added = acceptScheduleProposal.acceptEditedSteps(USER_ID, add.id(), target -> {
            written.add(target);
            return target;
        });
        acceptScheduleProposal.acceptEditedSteps(USER_ID, edit.id(), target -> {
            written.add(target);
            return target;
        });
        acceptScheduleProposal.acceptEditedCourse(USER_ID, course.id(), target -> {
            written.add(target);
            return target;
        });
        acceptScheduleProposal.acceptEditedChange(USER_ID, change.id(), target -> {
            written.add(target);
            return target;
        });

        assertThat(added.appliedScheduleIds()).containsExactly(report);
        assertThat(written).containsExactly(report, plan, trip, meeting);
        assertThat(stepsAddedTo).as("제안이 말한 줄은 반영하지 않는다").isEmpty();
        assertThat(updated).isEmpty();
        for (ScheduleProposal proposal : List.of(add, edit, course, change)) {
            ScheduleProposal reread =
                    proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
            assertThat(reread.status()).isEqualTo(ProposalStatus.ACCEPTED);
            assertThat(reread.acceptedEdited())
                    .as(proposal.type() + " 화면에서 저장했어요")
                    .isTrue();
        }
    }

    /** 그냥 받아들인 제안에는 고쳐서 받아들임 표시가 없다 — 둘을 가를 수 있어야 한다. */
    @Test
    void plainAcceptanceIsNotMarkedAsEdited() {
        UUID report = UUID.randomUUID();
        ScheduleProposal add = proposals.save(editing(ProposalType.ADD_STEPS, List.of(report)));

        acceptScheduleProposal.accept(USER_ID, add.id(), ScheduleAcceptChoices.none());

        ScheduleProposal reread = proposals.findByIdAndUserId(add.id(), USER_ID).orElseThrow();
        assertThat(reread.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(reread.acceptedEdited()).isFalse();
    }

    /** 적지 못하면 제안은 대기로 돌아가고 표시도 지워진다 — 다시 고쳐서 받거나 그냥 받을 수 있다. */
    @Test
    void acceptingEditedStepsReopensTheProposalWhenWritingFails() {
        ScheduleProposal add = proposals.save(editing(ProposalType.ADD_STEPS, List.of(UUID.randomUUID())));

        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedSteps(USER_ID, add.id(), target -> {
                    throw new IllegalStateException("too many steps");
                }))
                .isInstanceOf(IllegalStateException.class);

        ScheduleProposal reread = proposals.findByIdAndUserId(add.id(), USER_ID).orElseThrow();
        assertThat(reread.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(reread.acceptedEdited()).isFalse();
    }

    /**
     * 종류가 다른 길, 대상이 하나로 정해지지 않은 제안, 이미 처리한 제안, 남의 제안은 고쳐서 받지 않는다. 적는 일은 부르지 않고 제안은 그대로다.
     */
    @Test
    void acceptingEditedRefusesWrongKindsUnsettledTargetsResolvedAndOthersProposals() {
        ScheduleProposal steps = proposals.save(editing(ProposalType.ADD_STEPS, List.of(UUID.randomUUID())));
        ScheduleProposal course = proposals.save(editing(ProposalType.EDIT_COURSE, List.of(UUID.randomUUID())));
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, List.of(UUID.randomUUID())));
        ScheduleProposal unsettled = proposals.save(editing(ProposalType.EDIT_STEPS, List.of()));
        ScheduleProposal done = proposals.save(editing(ProposalType.EDIT_COURSE, List.of(UUID.randomUUID())));
        acceptScheduleProposal.acceptEditedCourse(USER_ID, done.id(), target -> target);
        List<UUID> written = new ArrayList<>();
        java.util.function.Function<UUID, UUID> write = target -> {
            written.add(target);
            return target;
        };

        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedSteps(USER_ID, course.id(), write))
                .isInstanceOf(ScheduleProposalNotEditableException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedCourse(USER_ID, steps.id(), write))
                .isInstanceOf(ScheduleProposalNotEditableException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedChange(USER_ID, steps.id(), write))
                .isInstanceOf(ScheduleProposalNotEditableException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedSteps(USER_ID, cancel.id(), write))
                .isInstanceOf(ScheduleProposalNotEditableException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedSteps(USER_ID, unsettled.id(), write))
                .isInstanceOf(ScheduleProposalNotEditableException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedCourse(USER_ID, done.id(), write))
                .isInstanceOf(ScheduleProposalAlreadyResolvedException.class);
        assertThatThrownBy(() -> acceptScheduleProposal.acceptEditedSteps(UUID.randomUUID(), steps.id(), write))
                .as("남의 제안은 있는지도 알리지 않는다")
                .isInstanceOf(ScheduleProposalNotFoundException.class);

        assertThat(written).isEmpty();
        for (ScheduleProposal proposal : List.of(steps, course, cancel, unsettled)) {
            assertThat(proposals
                            .findByIdAndUserId(proposal.id(), USER_ID)
                            .orElseThrow()
                            .status())
                    .isEqualTo(ProposalStatus.PENDING);
        }
    }

    /** 참여 답 카드 — AI가 읽은 답으로 답한다. 누른 버튼이 오면 그것이 이긴다. */
    @Test
    void answeringAnInviteUsesTheReadAnswerUnlessAButtonWasPressed() {
        UUID run = UUID.randomUUID();
        UUID night = UUID.randomUUID();
        ScheduleProposal read = proposals.save(answering(List.of(run), List.of(), "JOIN"));
        ScheduleProposal pressed = proposals.save(answering(List.of(night), List.of(), "JOIN"));

        acceptScheduleProposal.accept(USER_ID, read.id(), ScheduleAcceptChoices.none());
        acceptScheduleProposal.accept(USER_ID, pressed.id(), answeringWith("DECLINE", List.of()));

        assertThat(answered).containsExactly(run + "=JOIN", night + "=DECLINE");
        assertThat(created).isEmpty();
        assertThat(proposals.findByIdAndUserId(pressed.id(), USER_ID).orElseThrow())
                .satisfies(card -> {
                    assertThat(card.status()).isEqualTo(ProposalStatus.ACCEPTED);
                    assertThat(card.inviteAnswer()).as("처리한 카드는 누른 답을 남긴다").isEqualTo("DECLINE");
                });
    }

    /** 불참으로 답해도 요청은 열려 있다 — 같은 요청의 다른 답 카드는 답한 순간 닫힌다. */
    @Test
    void answeringAnInviteClosesTheOtherWaitingAnswersToIt() {
        UUID run = UUID.randomUUID();
        ScheduleProposal declined = proposals.save(answering(List.of(run), List.of(), "DECLINE"));
        ScheduleProposal sibling = proposals.save(answering(List.of(run), List.of(), "JOIN"));
        ScheduleProposal other = proposals.save(answering(List.of(UUID.randomUUID()), List.of(), "JOIN"));

        acceptScheduleProposal.accept(USER_ID, declined.id(), ScheduleAcceptChoices.none());

        assertThat(proposals
                        .findByIdAndUserId(sibling.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.REJECTED);
        assertThat(proposals
                        .findByIdAndUserId(other.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** AI가 답을 확신하지 못했고 버튼도 오지 않았으면 답하지 않는다 — 카드는 대기로 남는다. */
    @Test
    void answeringAnInviteWithoutAnyAnswerIsRefused() {
        ScheduleProposal card = proposals.save(answering(List.of(UUID.randomUUID()), List.of(), null));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, card.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(
                        com.jaeychoi.omnime.domain.interpretation.proposal.exception.InviteAnswerMissingException
                                .class);
        assertThat(answered).isEmpty();
        assertThat(proposals.findByIdAndUserId(card.id(), USER_ID).orElseThrow().status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 고르기 카드는 후보에서 고른 요청에 답한다. 고르지 않으면 대상을 모른다. */
    @Test
    void aPickingCardAnswersThePickedInvite() {
        UUID run = UUID.randomUUID();
        UUID party = UUID.randomUUID();
        ScheduleProposal card = proposals.save(answering(List.of(), List.of(run, party), "JOIN"));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, card.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(ScheduleProposalTargetUnknownException.class);
        acceptScheduleProposal.accept(USER_ID, card.id(), answeringWith(null, List.of(party)));

        assertThat(answered).containsExactly(party + "=JOIN");
    }

    @Test
    void acceptingCreatesAScheduleAndMarksTheProposalAccepted() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));

        ScheduleProposalAcceptResult result =
                acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(result.appliedScheduleIds()).hasSize(1);
        assertThat(result.failures()).isEmpty();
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

    /**
     * 뒤집기가 반영보다 앞에 오므로, 만들기가 실패하면 일정 없는 ACCEPTED가 남았다. 되돌려야 다시 수락할 수 있다.
     */
    @Test
    void aFailedCreateReopensTheProposalSoItCanBeAcceptedAgain() {
        ScheduleProposal proposal = proposals.save(pending(START_AT));
        ConfirmedScheduleCreator failing = (p, choices) -> {
            throw new IllegalStateException("database went away");
        };
        AcceptScheduleProposal accepting = new AcceptScheduleProposal(
                proposals,
                categories,
                failing,
                mutations,
                new InMemoryScheduleStepsLookup(),
                chosenTargets,
                targetTimes,
                cancelledArchive,
                UNDO_WINDOW);

        assertThatThrownBy(() -> accepting.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(IllegalStateException.class);

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());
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
                USER_ID, proposal.id(), new ScheduleAcceptChoices(OWNED_CATEGORY_ID, List.of(0, 30), List.of()));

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
        ScheduleProposal update = proposals.save(pendingOf(ProposalType.UPDATE, List.of()));
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, List.of()));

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
        ScheduleProposal update = proposals.save(pendingOf(ProposalType.UPDATE, List.of(targetId)));
        ScheduleProposal cancel = proposals.save(pendingOf(ProposalType.CANCEL, List.of(targetId)));

        assertThat(acceptScheduleProposal
                        .accept(USER_ID, update.id(), ScheduleAcceptChoices.none())
                        .appliedScheduleIds())
                .containsExactly(targetId);
        assertThat(acceptScheduleProposal
                        .accept(USER_ID, cancel.id(), ScheduleAcceptChoices.none())
                        .appliedScheduleIds())
                .containsExactly(targetId);

        assertThat(updated).containsExactly(targetId);
        assertThat(cancelled).containsExactly(targetId);
        assertThat(created).as("변경·취소는 일정을 새로 만들지 않는다").isEmpty();
    }

    /** 서버가 하나를 정하지 못했을 때 사용자가 고른 대상으로 반영한다. */
    @Test
    void appliesTheTargetTheUserPickedFromTheCandidates() {
        UUID picked = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(other, picked)));

        ScheduleProposalAcceptResult result =
                acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(picked));

        assertThat(result.appliedScheduleIds()).containsExactly(picked);
        assertThat(updated).containsExactly(picked);
    }

    /** 종일 일정에 온 분 이동은 그 대상만 건너뛰고, 사용자에게 까닭을 말한다. */
    @Test
    void skipsAnAllDayTargetOfAMinuteShiftAndSaysWhy() {
        UUID allDayTarget = UUID.randomUUID();
        UUID timed = UUID.randomUUID();
        allDay.add(allDayTarget);
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(allDayTarget, timed)));

        ScheduleProposalAcceptResult result = acceptScheduleProposal.accept(
                USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(allDayTarget, timed));

        assertThat(result.appliedScheduleIds()).containsExactly(timed);
        assertThat(result.failures()).containsExactly(new FailedScheduleTarget(allDayTarget, "종일 일정은 시각을 옮길 수 없어요."));
    }

    /** 전부 종일이면 반영된 것이 없다. 예외({@code ALL_DAY_TIME_SHIFT})가 그대로 오르고 제안은 대기로 돌아간다. */
    @Test
    void aMinuteShiftOnlyOnAllDayTargetsLeavesTheProposalPending() {
        UUID allDayTarget = UUID.randomUUID();
        allDay.add(allDayTarget);
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(allDayTarget)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(allDayTarget)))
                .isInstanceOf(
                        com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException.class);
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .extracting(ScheduleProposal::id)
                .contains(proposal.id());
    }

    /**
     * 고른 대상 전부에 같은 명령이 적용된다. SQL로 치면 {@code WHERE id IN (...)}이다 — "이번 주 회의
     * 전부 4시로"를 한 번에 처리하지 못하면 사용자가 같은 제안을 세 번 수락해야 한다.
     */
    @Test
    void appliesAnUpdateToEveryTargetTheUserPicked() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(first, second, third)));

        ScheduleProposalAcceptResult result =
                acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(first, third));

        assertThat(result.appliedScheduleIds()).containsExactly(first, third);
        assertThat(result.failures()).isEmpty();
        assertThat(updated).containsExactly(first, third);
    }

    /** 취소도 같다. 여러 회차를 한 번에 지우는 것이 이 기능이 있는 이유다. */
    @Test
    void cancelsEveryTargetTheUserPicked() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(offering(ProposalType.CANCEL, List.of(first, second)));

        ScheduleProposalAcceptResult result =
                acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(first, second));

        assertThat(result.appliedScheduleIds()).containsExactly(first, second);
        assertThat(cancelled).containsExactly(first, second);
    }

    /**
     * 후보는 이미 이 사용자의 일정만으로 추려져 있다. 그 밖의 id를 받아 주면 남의 일정 id를 실어 보내
     * 그 일정을 지우게 만들 수 있다.
     */
    @Test
    void refusesATargetThatWasNeverOffered() {
        ScheduleProposal proposal = proposals.save(offering(ProposalType.CANCEL, List.of(UUID.randomUUID())));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(UUID.randomUUID())))
                .isInstanceOf(ScheduleProposalTargetNotOfferedException.class);

        assertThat(cancelled).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("거절된 선택은 제안을 소진시키지 않는다")
                .hasSize(1);
    }

    /**
     * 내놓지 않은 id가 하나라도 섞이면 통째로 거절한다. 걸러 내고 나머지만 반영하면 사용자가 무엇이
     * 반영됐는지 모른 채 화면을 떠나고, 남의 일정 id를 실어 보내는 시도가 조용히 지나간다.
     */
    @Test
    void refusesTheWholeAcceptWhenOneOfThePickedTargetsWasNeverOffered() {
        UUID offered = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(offering(ProposalType.CANCEL, List.of(offered)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(offered, stranger)))
                .isInstanceOf(ScheduleProposalTargetNotOfferedException.class);

        assertThat(cancelled).as("하나도 반영되지 않는다").isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .hasSize(1);
    }

    /**
     * 한 대상의 실패가 나머지를 막지 않는다. 셋 중 하나가 이미 지워졌다고 전부 되돌리면 사용자는
     * 아무것도 못 한 채 같은 화면으로 돌아온다.
     */
    @Test
    void appliesTheRemainingTargetsWhenOneOfThemIsAlreadyGone() {
        UUID first = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        gone.add(missing);
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(first, missing, third)));

        ScheduleProposalAcceptResult result = acceptScheduleProposal.accept(
                USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(first, missing, third));

        assertThat(result.appliedScheduleIds()).containsExactly(first, third);
        assertThat(result.failures()).singleElement().satisfies(failure -> {
            assertThat(failure.scheduleId()).isEqualTo(missing);
            assertThat(failure.reason()).isNotBlank();
        });
        assertThat(updated).containsExactly(first, third);
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .as("하나라도 반영됐으면 제안은 소진된다")
                .isEqualTo(ProposalStatus.ACCEPTED);
    }

    /**
     * 전부 실패하면 예외가 올라간다. 200에 빈 목록을 돌려주면 클라이언트가 성공으로 오해하고, 제안은
     * 아무 일도 일어나지 않았는데 소진된 채로 남는다.
     */
    @Test
    void raisesTheFirstFailureWhenNoTargetCouldBeChanged() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        gone.add(first);
        gone.add(second);
        ScheduleProposal proposal = proposals.save(offering(ProposalType.CANCEL, List.of(first, second)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(first, second)))
                .isInstanceOf(ScheduleTargetGoneException.class);

        assertThat(cancelled).isEmpty();
        assertThat(proposals.findByUserIdAndStatus(USER_ID, ProposalStatus.PENDING))
                .as("아무것도 반영되지 않았으면 다시 시도할 수 있어야 한다")
                .hasSize(1);
    }

    /** 실패 사유는 사용자에게 그대로 보여줄 한 줄이다. 예외 이름이나 스택이 새어 나가면 안 된다. */
    @Test
    void reportsAFailureReasonWithoutLeakingTheExceptionItself() {
        UUID applied = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        gone.add(missing);
        ScheduleProposal proposal = proposals.save(offering(ProposalType.UPDATE, List.of(applied, missing)));

        ScheduleProposalAcceptResult result = acceptScheduleProposal.accept(
                USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(applied, missing));

        assertThat(result.failures())
                .singleElement()
                .extracting(FailedScheduleTarget::reason)
                .satisfies(reason ->
                        assertThat((String) reason).doesNotContain("Exception").doesNotContain(missing.toString()));
    }

    /** 서버가 이미 대상을 정한 제안은 고를 것이 없다. 빈 선택이 "이미 골랐다"로 거절되면 안 된다. */
    @Test
    void acceptsAResolvedProposalThatComesWithoutAnyPickedTarget() {
        UUID targetId = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.UPDATE, List.of(targetId)));

        assertThat(acceptScheduleProposal
                        .accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none())
                        .appliedScheduleIds())
                .containsExactly(targetId);
    }

    /** 서버가 이미 정한 대상을 사용자가 뒤늦게 바꿔 보내면 거절한다. 두 기기에서 열려 있으면 생긴다. */
    @Test
    void refusesToRetargetAProposalThatAlreadyPointsAtASchedule() {
        UUID targetId = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.UPDATE, List.of(targetId)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(UUID.randomUUID())))
                .isInstanceOf(ScheduleProposalTargetAlreadyChosenException.class);

        assertThat(updated).isEmpty();
    }

    /** 편집자로 함께하는 일정은 고를 수 있지만(변경), 지우기에는 고를 수 없다 — 지우기는 소유자만이다. */
    @Test
    void letsAnEditorPickASharedScheduleToChangeButNotToCancel() {
        UUID shared = UUID.randomUUID();
        owned.put(shared, new ChosenTargetLookup.ChosenTarget(true, false, true));
        ScheduleProposal change = proposals.save(proposalOf(ProposalType.UPDATE, List.of(), List.of()));
        ScheduleProposal cancel = proposals.save(proposalOf(ProposalType.CANCEL, List.of(), List.of()));

        acceptScheduleProposal.accept(USER_ID, change.id(), ScheduleAcceptChoices.ofTargets(shared));

        assertThat(updated).containsExactly(shared);
        assertThatThrownBy(() ->
                        acceptScheduleProposal.accept(USER_ID, cancel.id(), ScheduleAcceptChoices.ofTargets(shared)))
                .isInstanceOf(ScheduleProposalTargetNotOfferedException.class);
        assertThat(cancelled).isEmpty();
    }

    /**
     * 서버가 대상을 정하지 못했으면 <b>내민 후보 밖이어도</b> 사용자 본인의 쓰기 가능한 일정은 받는다. 후보가
     * 비었거나 빗나갔을 때 갈 곳이 없으면 카드는 막다른 길이 된다.
     */
    @Test
    void acceptsAnOwnWritableScheduleThatWasNeverOffered() {
        UUID searched = UUID.randomUUID();
        owned.put(searched, new ChosenTargetLookup.ChosenTarget(true, false, false));
        ScheduleProposal proposal = proposals.save(proposalOf(ProposalType.UPDATE, List.of(), List.of()));

        ScheduleProposalAcceptResult result =
                acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(searched));

        assertThat(result.appliedScheduleIds()).containsExactly(searched);
        assertThat(updated).containsExactly(searched);
    }

    /** 가져온 일정은 원본이 이긴다. 후보 밖에서 골라도 받지 않는다. */
    @Test
    void refusesAnImportedScheduleOutsideTheOffer() {
        UUID imported = UUID.randomUUID();
        owned.put(imported, new ChosenTargetLookup.ChosenTarget(false, false, false));
        ScheduleProposal proposal = proposals.save(proposalOf(ProposalType.CANCEL, List.of(), List.of()));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(imported)))
                .isInstanceOf(ScheduleProposalTargetNotOfferedException.class);

        assertThat(cancelled).isEmpty();
    }

    /**
     * 하위 작업은 할 일 성격에서만 보인다. 할 일이 아닌 일정을 고르면 <b>분명한 까닭으로</b> 거절하고 제안은 대기
     * 그대로다 — 앱은 종류를 할 일로 바꾼 뒤 다시 수락한다.
     */
    @Test
    void refusesToPutStepsIntoAScheduleThatIsNotATodo() {
        UUID todo = UUID.randomUUID();
        owned.put(todo, new ChosenTargetLookup.ChosenTarget(true, false, false));
        ScheduleProposal proposal = proposals.save(steps(List.of()));

        assertThatThrownBy(() ->
                        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(todo)))
                .isInstanceOf(ScheduleProposalTargetNotATodoException.class);

        assertThat(stepsAddedTo).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 종류를 할 일로 바꾼 뒤 다시 수락하면 넣는다. */
    @Test
    void putsStepsIntoAChosenTodoOutsideTheOffer() {
        UUID todo = UUID.randomUUID();
        owned.put(todo, new ChosenTargetLookup.ChosenTarget(true, true, false));
        ScheduleProposal proposal = proposals.save(steps(List.of()));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(todo));

        assertThat(stepsAddedTo).containsExactly(todo);
    }

    /** 찾은 뒤에 3시 회의가 4시로 옮겨졌다. 새 앱이 청하면 반영하지 않고 무엇이 바뀌었는지 알린다. */
    @Test
    void refusesWhenTheTargetMovedAndTheAppAskedToCheck() {
        UUID meeting = UUID.randomUUID();
        TargetSnapshot found = new TargetSnapshot(START_AT, START_AT.plusHours(1), false);
        TargetSnapshot moved = new TargetSnapshot(START_AT.plusHours(1), START_AT.plusHours(2), false);
        currentTimes.put(meeting, moved);
        ScheduleProposal proposal =
                proposals.save(withSnapshots(pendingOf(ProposalType.UPDATE, List.of(meeting)), Map.of(meeting, found)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(USER_ID, proposal.id(), checkingStale()))
                .isInstanceOfSatisfying(
                        ScheduleProposalTargetChangedException.class, changed -> assertThat(changed.changes())
                                .containsExactly(new TargetChange(meeting, found, moved)));

        assertThat(updated).isEmpty();
        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .as("묻고 다시 수락할 수 있게 대기 그대로다")
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 옛 앱은 이 오류를 모른다. 청하지 않으면 지금처럼 반영된다. */
    @Test
    void appliesAsBeforeWhenTheAppDidNotAskToCheck() {
        UUID meeting = UUID.randomUUID();
        currentTimes.put(meeting, new TargetSnapshot(START_AT.plusHours(1), START_AT.plusHours(2), false));
        ScheduleProposal proposal = proposals.save(withSnapshots(
                pendingOf(ProposalType.UPDATE, List.of(meeting)),
                Map.of(meeting, new TargetSnapshot(START_AT, START_AT.plusHours(1), false))));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(updated).containsExactly(meeting);
    }

    @Test
    void appliesWhenNothingChanged() {
        UUID meeting = UUID.randomUUID();
        TargetSnapshot found = new TargetSnapshot(START_AT, START_AT.plusHours(1), false);
        // 같은 순간을 다른 오프셋으로 읽어 왔다. 바뀐 것이 아니다.
        currentTimes.put(
                meeting,
                new TargetSnapshot(
                        START_AT.withOffsetSameInstant(java.time.ZoneOffset.ofHours(9)), START_AT.plusHours(1), false));
        ScheduleProposal proposal =
                proposals.save(withSnapshots(pendingOf(ProposalType.CANCEL, List.of(meeting)), Map.of(meeting, found)));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), checkingStale());

        assertThat(cancelled).containsExactly(meeting);
    }

    /** 후보에서 고른 일정도 찾을 때 시각이 남아 있어 견준다. 종일로 바뀐 것도 바뀐 것이다. */
    @Test
    void checksACandidateTheUserPicked() {
        UUID picked = UUID.randomUUID();
        TargetSnapshot found = new TargetSnapshot(START_AT, START_AT.plusHours(1), false);
        currentTimes.put(picked, new TargetSnapshot(START_AT, START_AT.plusHours(1), true));
        ScheduleProposal proposal =
                proposals.save(withSnapshots(offering(ProposalType.UPDATE, List.of(picked)), Map.of(picked, found)));

        assertThatThrownBy(() -> acceptScheduleProposal.accept(
                        USER_ID,
                        proposal.id(),
                        new ScheduleAcceptChoices(null, List.of(), List.of(picked), List.of(), true)))
                .isInstanceOf(ScheduleProposalTargetChangedException.class);
    }

    /** 찾을 때 시각이 없는 대상(옛 제안, 직접 고른 일정)과 이미 지워진 대상은 견줄 수 없어 넘어간다. */
    @Test
    void skipsTargetsItCannotCompare() {
        UUID old = UUID.randomUUID();
        UUID deleted = UUID.randomUUID();
        currentTimes.put(old, new TargetSnapshot(START_AT.plusDays(1), START_AT.plusDays(1), false));
        ScheduleProposal proposal = proposals.save(withSnapshots(
                pendingOf(ProposalType.UPDATE, List.of(old, deleted)),
                Map.of(deleted, new TargetSnapshot(START_AT, START_AT, false))));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), checkingStale());

        assertThat(updated).containsExactly(old, deleted);
    }

    /** 수락해 지운 일정은 되돌릴 수 있게 지우기 직전의 사본과 기한을 남긴다. 못 지운 대상의 사본은 버린다. */
    @Test
    void keepsACopyOfEveryScheduleTheCancelDeleted() {
        UUID first = UUID.randomUUID();
        UUID alreadyGone = UUID.randomUUID();
        gone.add(alreadyGone);
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.CANCEL, List.of(first, alreadyGone)));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        ScheduleProposal stored =
                proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
        assertThat(stored.undo().cancelled())
                .extracting(copy -> copy.scheduleId())
                .containsExactly(first);
        assertThat(stored.undo().undoableUntil()).isEqualTo(NOW.plus(java.time.Duration.ofDays(7)));
    }

    @Test
    void keepsNoCopyForAnUpdate() {
        UUID meeting = UUID.randomUUID();
        ScheduleProposal proposal = proposals.save(pendingOf(ProposalType.UPDATE, List.of(meeting)));

        acceptScheduleProposal.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .undo()
                        .hasCopies())
                .isFalse();
    }

    private static ScheduleAcceptChoices checkingStale() {
        return new ScheduleAcceptChoices(null, List.of(), List.of(), List.of(), true);
    }

    private static ScheduleProposal withSnapshots(ScheduleProposal proposal, Map<UUID, TargetSnapshot> snapshots) {
        return proposal.withTargetSearch(new TargetSearch(null, snapshots));
    }

    private static ScheduleProposal steps(List<UUID> candidateIds) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.ADD_STEPS,
                List.of(),
                candidateIds,
                ProposalReviewReason.TARGET_NOT_FOUND,
                0.92,
                false,
                "발표 준비에 팀원 미팅 추가해줘",
                List.of(),
                new ScheduleDraft(
                        "발표 준비", null, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown(),
                List.of("팀원 미팅"),
                StepEdits.none(),
                null,
                0);
    }

    /** 하위 작업·코스 제안. 대상이 비었으면 서버가 정하지 못한 것이다. */
    private static ScheduleProposal editing(ProposalType type, List<UUID> targetScheduleIds) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                type,
                targetScheduleIds,
                List.of(),
                targetScheduleIds.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : null,
                0.92,
                false,
                "발표 준비에 팀원 미팅 추가해줘",
                List.of(),
                new ScheduleDraft(
                        "발표 준비", null, null, null, null, null, null, null, null, null, null, null, null, null, null),
                InterpretationTrace.unknown(),
                type.touchesSteps() ? List.of("팀원 미팅") : List.of(),
                StepEdits.none(),
                null,
                0,
                type.touchesCourse()
                        ? CourseEdits.said(List.of(CourseEdit.add(new CourseStopSet(null, 1, null, "경포대", null))))
                        : CourseEdits.none());
    }

    /** 서버가 대상을 정한 제안. 후보는 남지 않는다. */
    private static ScheduleProposal pendingOf(ProposalType type, List<UUID> targetScheduleIds) {
        return proposalOf(type, targetScheduleIds, List.of());
    }

    /** 서버가 정하지 못해 후보만 실어 보낸 제안. 사용자가 그중에서 고른다. */
    private static ScheduleProposal offering(ProposalType type, List<UUID> candidateIds) {
        return proposalOf(type, List.of(), candidateIds);
    }

    private static ScheduleProposal proposalOf(
            ProposalType type, List<UUID> targetScheduleIds, List<UUID> candidateIds) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                START_AT,
                null,
                null,
                null,
                START_AT.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        return ScheduleProposal.pending(
                USER_ID,
                null,
                type,
                targetScheduleIds,
                candidateIds,
                targetScheduleIds.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : null,
                0.92,
                false,
                "회의 4시로 미뤄졌어요",
                List.of(),
                draft,
                InterpretationTrace.unknown());
    }

    private static ScheduleProposal answering(List<UUID> targets, List<UUID> candidates, String answer) {
        return ScheduleProposal.answeringInvite(
                USER_ID,
                null,
                targets,
                candidates,
                answer,
                targets.isEmpty() ? ProposalReviewReason.TARGET_AMBIGUOUS : ProposalReviewReason.AUTOMATION_MODE,
                0.95,
                "토요일 러닝 갈게",
                new ScheduleDraft(
                        "한강 10km", START_AT, null, null, null, null, false, null, null, null, null, null, null, null,
                        null),
                null);
    }

    private static ScheduleAcceptChoices answeringWith(String answer, List<UUID> targets) {
        return new ScheduleAcceptChoices(null, List.of(), targets, List.of(), false, null, Map.of(), answer);
    }

    private static ScheduleProposal pending(OffsetDateTime startAt) {
        ScheduleDraft draft = new ScheduleDraft(
                "회의",
                startAt,
                null,
                null,
                null,
                startAt == null ? null : startAt.plusHours(1),
                null,
                "강남",
                null,
                null,
                null,
                null,
                null,
                null,
                null);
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
