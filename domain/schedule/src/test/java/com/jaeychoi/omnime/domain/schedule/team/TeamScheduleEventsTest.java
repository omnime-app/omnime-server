package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;

/** 모임 일정의 일이 알림 쪽으로 넘어가는 자리 — 누구의 무슨 일이 넘어가고, 무엇은 넘어가지 않나. */
class TeamScheduleEventsTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    @Test
    void creatingAskesEveryInviteeButAnAnniversaryAsksNobody() {
        world.selected(true, AMY, BEN);
        world.create.create(LEADER, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));

        assertThat(world.events.seen).containsExactly("requested " + AMY, "requested " + BEN);
    }

    @Test
    void decliningAndSwitchingToJoinAreReportedOnceEach() {
        Schedule review = world.selected(true, AMY);
        world.events.seen.clear();

        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.DECLINE);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);

        assertThat(world.events.seen).containsExactly("declined " + AMY, "rejoined " + AMY);
    }

    @Test
    void joiningAnInviteRightAwayIsNotReported() {
        Schedule review = world.selected(true, AMY);
        world.events.seen.clear();

        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);

        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void applyingAndTheOwnersDecisionAreReported() {
        Schedule review = world.selected(true, AMY);
        world.events.seen.clear();

        world.apply.apply(BEN, review.id());
        world.apply.apply(BEN, review.id());
        world.decide.accept(CREATOR, review.id(), BEN);
        world.decide.accept(CREATOR, review.id(), BEN);

        assertThat(world.events.seen).containsExactly("applied " + BEN, "decided " + BEN + " ACCEPTED");
    }

    @Test
    void aDeclinedApplicationIsReported() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());
        world.events.seen.clear();

        world.decide.decline(CREATOR, review.id(), BEN);

        assertThat(world.events.seen).containsExactly("decided " + BEN + " DECLINED");
    }

    @Test
    void leavingIsReportedButTakingAnAnniversaryOutIsNot() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        Schedule birthday =
                world.create.create(LEADER, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));
        world.events.seen.clear();

        world.deleteOrLeave.leave(AMY, review.id());
        world.deleteOrLeave.leave(AMY, birthday.id());

        assertThat(world.events.seen).containsExactly("left " + AMY);
    }

    @Test
    void theOwnersDeleteReachesTheParticipantsWithTheTitle() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(BEN, review.id(), TeamScheduleAnswer.JOIN);
        world.events.seen.clear();

        world.deleteOrLeave.delete(CREATOR, review.id());

        assertThat(world.events.seen).containsExactly("deleted 디자인 리뷰 by " + CREATOR + " to " + List.of(AMY, BEN));
    }

    @Test
    void decliningASeriesReconfirmIsADeclineNotALeaveAndAnOccurrenceDeclineIsSilent() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(BEN, review.id(), TeamScheduleAnswer.JOIN);
        world.records.save(
                TeamScheduleRequest.pending(review.id(), AMY, TeamRequestKind.RECONFIRM, null, TeamScheduleWorld.NOW));
        LocalDate day = TeamScheduleWorld.TOMORROW.toLocalDate();
        world.records.save(
                TeamScheduleRequest.pending(review.id(), BEN, TeamRequestKind.RECONFIRM, day, TeamScheduleWorld.NOW));
        world.events.seen.clear();

        world.reconfirm.answer(AMY, review.id(), null, TeamScheduleAnswer.DECLINE);
        world.reconfirm.answer(BEN, review.id(), day, TeamScheduleAnswer.DECLINE);

        assertThat(world.events.seen).containsExactly("declined " + AMY);
        assertThat(world.members.find(review.id(), AMY)).isEmpty();
    }
}
