package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamApplicationNotFoundException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamResponder;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswerNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleApplyNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleRejoinNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleResponses;

/** 답하기·참여로 바꾸기·신청·신청 취소·받기·나가기 뒤 다시 신청·답 현황·기념일 빼기와 다시 넣기. */
class TeamScheduleRespondTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    @Test
    void joiningPutsTheScheduleInTheCalendarAsAnEditor() {
        Schedule review = world.plainToAll();

        MyPlace place = world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);

        assertThat(place).isEqualTo(MyPlace.PARTICIPANT);
        assertThat(world.members.find(review.id(), AMY).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(world.requestsOf(AMY, review)).singleElement().satisfies(invite -> {
            assertThat(invite.status()).isEqualTo(TeamRequestStatus.ACCEPTED);
            assertThat(invite.decidedBy()).isEqualTo(AMY);
        });
        assertThat(world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN))
                .isEqualTo(MyPlace.PARTICIPANT);
        assertThat(world.members.membersOf(review.id())).hasSize(1);
    }

    @Test
    void decliningThenSwitchingToJoinWorks() {
        Schedule review = world.plainToAll();

        assertThat(world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE))
                .isEqualTo(MyPlace.DECLINED);
        assertThat(world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE))
                .isEqualTo(MyPlace.DECLINED);
        assertThat(world.placeOf(AMY, review)).isEqualTo(MyPlace.DECLINED);

        assertThat(world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN))
                .isEqualTo(MyPlace.PARTICIPANT);
    }

    @Test
    void anExpiredInviteCanStillSwitchToJoin() {
        Schedule review = world.plainToAll();
        TeamScheduleRequest invite = world.requestsOf(AMY, review).getFirst();
        world.records.save(invite.decided(TeamRequestStatus.EXPIRED, null, TeamScheduleWorld.NOW));

        assertThat(world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN))
                .isEqualTo(MyPlace.PARTICIPANT);
    }

    @Test
    void refusesAnswersFromPeopleWhoWereNotInvited() {
        Schedule review = world.selected(true, AMY);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);

        assertThatThrownBy(() -> world.answer.answer(BEN, review.id(), TeamScheduleAnswer.JOIN))
                .isInstanceOf(TeamScheduleAnswerNotAllowedException.class);
        assertThatThrownBy(() -> world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE))
                .isInstanceOf(TeamScheduleAnswerNotAllowedException.class);
        assertThatThrownBy(() -> world.answer.answer(STRANGER, review.id(), TeamScheduleAnswer.JOIN))
                .isInstanceOf(ScheduleNotFoundException.class);
    }

    @Test
    void anEndedTeamIsReadOnlyForAnswers() {
        Schedule review = world.plainToAll();
        world.teams.changeStatus(world.team, TeamLifecycle.ARCHIVED);

        assertThatThrownBy(() -> world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.READ_ONLY));
    }

    @Test
    void appliesAndCancelsAndAppliesAgainOnTheSameRow() {
        Schedule review = world.selected(true, AMY);

        assertThat(world.apply.apply(BEN, review.id())).isEqualTo(MyPlace.APPLIED);
        assertThat(world.apply.apply(BEN, review.id())).isEqualTo(MyPlace.APPLIED);
        assertThat(world.apply.cancel(BEN, review.id())).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(world.apply.cancel(BEN, review.id())).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(world.apply.apply(BEN, review.id())).isEqualTo(MyPlace.APPLIED);

        assertThat(world.requestsOf(BEN, review)).singleElement().satisfies(row -> assertThat(
                        row.is(TeamRequestKind.APPLY, TeamRequestStatus.PENDING))
                .isTrue());
    }

    @Test
    void aDeclinedApplicantCannotApplyAgain() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());

        world.decide.decline(CREATOR, review.id(), BEN);

        assertThat(world.placeOf(BEN, review)).isEqualTo(MyPlace.APPLY_DECLINED);
        assertThatThrownBy(() -> world.apply.apply(BEN, review.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);
        assertThatThrownBy(() -> world.apply.cancel(BEN, review.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);
    }

    @Test
    void refusesApplicationsWhereTheScheduleDoesNotTakeThemOrIsOver() {
        Schedule closed = world.selected(false, AMY);
        Schedule past = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(
                        TeamScheduleWorld.meeting(TOMORROW.minusDays(3)),
                        TeamCategoryType.PLAIN,
                        TeamAudience.SELECTED,
                        List.of(AMY),
                        true));

        assertThatThrownBy(() -> world.apply.apply(LEADER, closed.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);
        assertThatThrownBy(() -> world.apply.apply(AMY, closed.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);
        assertThatThrownBy(() -> world.apply.apply(BEN, past.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);
    }

    @Test
    void theCreatorAcceptsAnApplicationOnce() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());

        world.decide.accept(CREATOR, review.id(), BEN);
        world.decide.accept(CREATOR, review.id(), BEN);

        assertThat(world.placeOf(BEN, review)).isEqualTo(MyPlace.PARTICIPANT);
        assertThat(world.members.membersOf(review.id())).hasSize(1);
        assertThatThrownBy(() -> world.decide.decline(CREATOR, review.id(), BEN))
                .isInstanceOf(TeamApplicationNotFoundException.class);
    }

    @Test
    void onlyTheCreatorDecidesAndOnlyOnPendingApplications() {
        Schedule review = world.selected(true, AMY);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.apply.apply(BEN, review.id());

        assertThatThrownBy(() -> world.decide.accept(AMY, review.id(), BEN))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.OWNER_ONLY));
        assertThatThrownBy(() -> world.decide.accept(CREATOR, review.id(), LEADER))
                .isInstanceOf(TeamApplicationNotFoundException.class);
    }

    @Test
    void anApplicantWhoLeftTheTeamCannotBeAccepted() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());
        world.teams.leave(world.team, BEN);

        assertThatThrownBy(() -> world.decide.accept(CREATOR, review.id(), BEN))
                .isInstanceOf(TeamApplicationNotFoundException.class);
    }

    @Test
    void leavingCancelsTheAnswersSoThePersonCanApplyAgain() {
        Schedule review = world.selected(true, AMY);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);

        world.deleteOrLeave.leave(AMY, review.id());

        assertThat(world.requestsOf(AMY, review)).singleElement().satisfies(invite -> assertThat(invite.status())
                .isEqualTo(TeamRequestStatus.CANCELED));
        assertThat(world.placeOf(AMY, review)).isEqualTo(MyPlace.CAN_APPLY);
        assertThat(world.apply.apply(AMY, review.id())).isEqualTo(MyPlace.APPLIED);
    }

    @Test
    void showsTheCreatorWhoJoinedWhoIsWaitingAndWhoDeclined() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(BEN, review.id(), TeamScheduleAnswer.DECLINE);

        TeamScheduleResponses seen = world.responses.responses(CREATOR, review.id());

        assertThat(seen.participants()).extracting(TeamResponder::name).containsExactly("현우");
        assertThat(seen.pending()).extracting(TeamResponder::name).containsExactly("모임장");
        assertThat(seen.declined()).extracting(TeamResponder::name).containsExactly("서연");
        assertThatThrownBy(() -> world.responses.responses(AMY, review.id()))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.OWNER_ONLY));
    }

    @Test
    void listsInvitesThatClosedWithoutAnAnswerSeparately() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE);
        TeamScheduleRequest unanswered = world.requestsOf(BEN, review).getFirst();
        world.records.save(unanswered.decided(TeamRequestStatus.EXPIRED, null, TeamScheduleWorld.NOW));

        TeamScheduleResponses seen = world.responses.responses(CREATOR, review.id());

        assertThat(seen.noResponse()).extracting(TeamResponder::name).containsExactly("서연");
        assertThat(seen.declined()).extracting(TeamResponder::name).containsExactly("현우");
        assertThat(seen.pending()).extracting(TeamResponder::name).containsExactly("모임장");
    }

    @Test
    void leavingTheTeamClearsTheAnniversaryOptOutSoRejoiningTheTeamAddsThemAgain() {
        Schedule birthday =
                world.create.create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));
        Schedule meeting = world.plainToAll();
        world.deleteOrLeave.leave(AMY, birthday.id());
        world.teams.leave(world.team, AMY);

        world.anniversaries.memberLeft(world.team, AMY);

        assertThat(world.requestsOf(AMY, birthday)).isEmpty();
        assertThat(world.requestsOf(AMY, meeting)).hasSize(1);
        world.teams.join(world.team, AMY, TeamMemberRole.MEMBER);
        world.anniversaries.memberJoined(world.team, AMY);
        assertThat(world.placeOf(AMY, birthday)).isEqualTo(MyPlace.PARTICIPANT);
    }

    @Test
    void listsPendingApplicationsForTheCreatorOnly() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());
        world.apply.apply(LEADER, review.id());

        assertThat(world.responses.applications(CREATOR, review.id()))
                .extracting(TeamResponder::userId)
                .containsExactly(BEN, LEADER);
        assertThatThrownBy(() -> world.responses.applications(BEN, review.id()))
                .isInstanceOf(SchedulePermissionDeniedException.class);
    }

    @Test
    void aMemberWhoTakesAnAnniversaryOutCanPutItBackAndIsNotReAddedMeanwhile() {
        Schedule birthday =
                world.create.create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));

        world.deleteOrLeave.leave(AMY, birthday.id());

        assertThat(world.placeOf(AMY, birthday)).isEqualTo(MyPlace.REMOVED);
        assertThat(world.access.of(AMY, birthday.id()).isTeamVisitor()).isTrue();
        assertThat(world.requestsOf(AMY, birthday)).singleElement().satisfies(marker -> assertThat(
                        marker.is(TeamRequestKind.INVITE, TeamRequestStatus.CANCELED))
                .isTrue());
        world.anniversaries.memberJoined(world.team, AMY);
        assertThat(world.members.find(birthday.id(), AMY)).isEmpty();
        assertThatThrownBy(() -> world.apply.apply(AMY, birthday.id()))
                .isInstanceOf(TeamScheduleApplyNotAllowedException.class);

        assertThat(world.rejoin.rejoin(AMY, birthday.id())).isEqualTo(MyPlace.PARTICIPANT);
        assertThat(world.rejoin.rejoin(AMY, birthday.id())).isEqualTo(MyPlace.PARTICIPANT);
        assertThat(world.members.find(birthday.id(), AMY).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);

        world.deleteOrLeave.leave(AMY, birthday.id());
        assertThat(world.placeOf(AMY, birthday)).isEqualTo(MyPlace.REMOVED);
    }

    @Test
    void putsLaterTeammatesIntoTheAnniversariesWhenTheyJoin() {
        Schedule birthday =
                world.create.create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));
        Schedule meeting = world.plainToAll();
        java.util.UUID late = java.util.UUID.randomUUID();
        world.teams.join(world.team, late, TeamMemberRole.MEMBER);

        world.anniversaries.memberJoined(world.team, late);
        world.anniversaries.memberJoined(world.team, late);

        assertThat(world.members.find(birthday.id(), late).orElseThrow().role()).isEqualTo(ScheduleRole.EDITOR);
        assertThat(world.members.membersOf(birthday.id())).hasSize(4);
        assertThat(world.members.find(meeting.id(), late)).isEmpty();
        assertThat(world.placeOf(late, meeting)).isEqualTo(MyPlace.CAN_APPLY);
    }

    @Test
    void refusesRejoiningAnythingButAnAnniversaryOneTookOut() {
        Schedule meeting = world.plainToAll();

        assertThatThrownBy(() -> world.rejoin.rejoin(AMY, meeting.id()))
                .isInstanceOf(TeamScheduleRejoinNotAllowedException.class);
        assertThatThrownBy(() -> world.answer.answer(
                        AMY,
                        world.create
                                .create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY))
                                .id(),
                        TeamScheduleAnswer.JOIN))
                .isInstanceOf(TeamScheduleAnswerNotAllowedException.class);
    }
}
