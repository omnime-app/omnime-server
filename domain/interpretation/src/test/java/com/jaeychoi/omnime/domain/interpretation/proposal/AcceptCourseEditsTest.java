package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdit;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseEdits;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopLine;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopSet;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.CourseStopWords;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourse;
import com.jaeychoi.omnime.domain.interpretation.proposal.course.ItineraryCourses;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.CourseEditsNothingToApplyException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.InMemoryCancelledScheduleArchive;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.UndoWindow;

/**
 * 코스 고치기를 수락한다. 반영은 {@link ConfirmedScheduleMutator#editCourse}가 한 번에 하고(대역), 여기서 보는 것은 수락의 몫이다 —
 * 반영하기 직전의 코스를 남기는지(되돌리기의 재료), 반영이 실패하면 제안이 대기로 돌아가는지.
 */
class AcceptCourseEditsTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID TRIP = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-28T00:00:00Z");

    private final InMemoryScheduleProposals proposals = new InMemoryScheduleProposals();
    private final List<UUID> edited = new ArrayList<>();
    private final CourseStopLine cafe =
            new CourseStopLine(UUID.randomUUID(), LocalDate.of(2026, 10, 3), LocalTime.of(10, 0), "안목 카페", "안목");

    private RuntimeException failure;

    private final ConfirmedScheduleMutator mutations = new ConfirmedScheduleMutator() {
        @Override
        public UUID update(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("일정을 바꾸지 않는다");
        }

        @Override
        public UUID cancel(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("일정을 지우지 않는다");
        }

        @Override
        public UUID addSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 건드리지 않는다");
        }

        @Override
        public UUID editSteps(ScheduleProposal proposal, UUID targetId) {
            throw new AssertionError("하위 작업을 건드리지 않는다");
        }

        @Override
        public UUID editCourse(ScheduleProposal proposal, UUID targetId) {
            if (failure != null) {
                throw failure;
            }
            edited.add(targetId);
            return targetId;
        }
    };

    private final ItineraryCourses courses = new ItineraryCourses() {
        @Override
        public Optional<ItineraryCourse> courseOf(UUID userId, UUID scheduleId) {
            return Optional.of(new ItineraryCourse(
                    TRIP,
                    "강릉 여행",
                    OffsetDateTime.parse("2026-10-03T00:00+09:00"),
                    OffsetDateTime.parse("2026-10-05T00:00+09:00"),
                    LocalDate.of(2026, 10, 3),
                    LocalDate.of(2026, 10, 4),
                    List.of(cafe)));
        }

        @Override
        public List<ItineraryCourse> ongoingOrUpcoming(UUID userId, LocalDate today) {
            return List.of();
        }
    };

    private final AcceptScheduleProposal accept = new AcceptScheduleProposal(
            proposals,
            (userId, categoryId) -> {},
            (proposal, choices) -> UUID.randomUUID(),
            mutations,
            new InMemoryScheduleStepsLookup(),
            (userId, scheduleIds) -> Map.of(),
            (userId, scheduleIds) -> Map.of(),
            new InMemoryCancelledScheduleArchive(),
            new UndoWindow(Duration.ofDays(7), Clock.fixed(NOW, ZoneOffset.UTC)),
            courses);

    @Test
    void appliesTheEditsAndKeepsTheCourseAsItWasBefore() {
        ScheduleProposal proposal = proposals.save(courseEdit(List.of(TRIP)));

        accept.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none());

        ScheduleProposal accepted =
                proposals.findByIdAndUserId(proposal.id(), USER_ID).orElseThrow();
        assertThat(edited).containsExactly(TRIP);
        assertThat(accepted.status()).isEqualTo(ProposalStatus.ACCEPTED);
        assertThat(accepted.courseEdits().before()).as("되돌리기의 재료").containsExactly(cafe);
        assertThat(accepted.courseEdits().lines()).hasSize(1);
    }

    /** 반영이 실패하면(그사이 그 곳이 지워졌다 등) 제안은 대기로 돌아가 다시 수락하거나 무시할 수 있다. */
    @Test
    void leavesTheProposalPendingWhenTheCourseCannotBeEdited() {
        ScheduleProposal proposal = proposals.save(courseEdit(List.of(TRIP)));
        failure = new CourseEditsNothingToApplyException(TRIP);

        assertThatThrownBy(() -> accept.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.none()))
                .isInstanceOf(CourseEditsNothingToApplyException.class);

        assertThat(proposals
                        .findByIdAndUserId(proposal.id(), USER_ID)
                        .orElseThrow()
                        .status())
                .isEqualTo(ProposalStatus.PENDING);
    }

    /** 여정을 정하지 못한 제안은 사용자가 고른 여정에 반영한다 — 곳은 반영하는 쪽이 그 코스에서 찾는다. */
    @Test
    void appliesToTheTripTheUserPicked() {
        ScheduleProposal proposal = proposals.save(courseEdit(List.of())
                .retargeted(
                        List.of(), List.of(TRIP), ProposalReviewReason.TARGET_AMBIGUOUS, false, TargetSearch.none()));

        accept.accept(USER_ID, proposal.id(), ScheduleAcceptChoices.ofTargets(TRIP));

        assertThat(edited).containsExactly(TRIP);
    }

    private ScheduleProposal courseEdit(List<UUID> targets) {
        return ScheduleProposal.pending(
                USER_ID,
                null,
                ProposalType.EDIT_COURSE,
                targets,
                List.of(),
                ProposalReviewReason.AUTOMATION_MODE,
                0.9,
                false,
                "안목 카페 11시로",
                List.of(),
                ScheduleDraft.empty(),
                InterpretationTrace.unknown(),
                List.of(),
                StepEdits.none(),
                null,
                0,
                CourseEdits.said(List.of(CourseEdit.change(
                        new CourseStopWords("안목 카페", null, null, null),
                        new CourseStopSet(null, null, LocalTime.of(11, 0), null, null)))));
    }
}
