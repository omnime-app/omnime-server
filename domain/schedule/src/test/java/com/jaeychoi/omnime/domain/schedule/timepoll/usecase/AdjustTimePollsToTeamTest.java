package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollApplyNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 사람이 바뀔 때(설계 4절 ③) — 들어옴·참여 신청·나감·만든 사람 나감·모임이 끝남. */
class AdjustTimePollsToTeamTest {

    private static final UUID NEWBIE = UUID.randomUUID();

    private final TimePollWorld world = new TimePollWorld();

    @Test
    void asksANewMemberInOpenPollsToEveryoneOnlyAndOnlyOnce() {
        TimePoll toAll = world.created();
        TimePoll selected =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        TimePoll closed = world.created();
        world.close.close(CREATOR, closed.id());
        world.events.seen.clear();
        world.teams.join(world.team, NEWBIE, TeamMemberRole.MEMBER);

        world.adjust.memberJoined(world.team, NEWBIE);
        world.adjust.memberJoined(world.team, NEWBIE);

        assertThat(world.polls.membersOf(toAll.id()))
                .contains(new TimePollMember(NEWBIE, TimePollJoinedVia.JOINED_TEAM, TimePollAnswer.PENDING, null));
        assertThat(world.polls.membersOf(selected.id()))
                .extracting(TimePollMember::userId)
                .doesNotContain(NEWBIE);
        assertThat(world.polls.membersOf(closed.id()))
                .extracting(TimePollMember::userId)
                .doesNotContain(NEWBIE);
        assertThat(world.events.seen).containsExactly("asked " + NEWBIE);
        assertThat(world.polls.locks).as("모임의 투표 행들을 id 차례로 잠근다").contains(toAll.id(), selected.id());
    }

    @Test
    void autoCloseWaitsForTheNewMember() {
        TimePoll poll = world.created();
        world.teams.join(world.team, NEWBIE, TeamMemberRole.MEMBER);
        world.adjust.memberJoined(world.team, NEWBIE);

        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());
        world.answer.answer(BEN, poll.id(), TimePollReply.nothingWorks());
        world.answer.answer(LEADER, poll.id(), TimePollReply.nothingWorks());

        assertThat(world.polls.find(poll.id()).orElseThrow().isOpen()).isTrue();
        world.answer.answer(NEWBIE, poll.id(), TimePollReply.nothingWorks());
        assertThat(world.polls.find(poll.id()).orElseThrow().closeReason()).isEqualTo(TimePollCloseReason.ALL_ANSWERED);
    }

    @Test
    void letsAMemberApplyToAnOpenSelectedPollWithoutApproval() {
        TimePoll selected =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.events.seen.clear();

        world.apply.apply(BEN, selected.id());
        world.apply.apply(BEN, selected.id());

        assertThat(world.polls.membersOf(selected.id()))
                .extracting(TimePollMember::userId, TimePollMember::joinedVia, TimePollMember::answer)
                .contains(tuple(BEN, TimePollJoinedVia.APPLIED, TimePollAnswer.PENDING))
                .hasSize(3);
        assertThat(world.events.seen).as("신청은 알리지 않는다").isEmpty();
        assertThat(world.view.view(BEN, selected.id(), TimePollWorld.SEOUL).me().answer())
                .isEqualTo(TimePollAnswer.PENDING);
    }

    @Test
    void refusesApplicationsWhereTheyAreNotTaken() {
        TimePoll toAll = world.created();
        TimePoll noApply =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        TimePoll closed =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.close.close(CREATOR, closed.id());
        world.polls.put(withApplyOpen(noApply));

        assertThat(world.apply.apply(AMY, toAll.id()).id()).as("이미 물어본 사람은 그대로").isEqualTo(toAll.id());
        assertThatThrownBy(() -> world.apply.apply(BEN, noApply.id()))
                .isInstanceOf(TimePollApplyNotAllowedException.class);
        assertThatThrownBy(() -> world.apply.apply(BEN, closed.id())).isInstanceOf(TimePollClosedException.class);
        assertThatThrownBy(() -> world.apply.apply(STRANGER, toAll.id())).isInstanceOf(TimePollNotFoundException.class);
    }

    @Test
    void removesALeavingMemberAndClosesWhenEveryoneLeftHasAnswered() {
        TimePoll poll = world.created();
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_16, 18, 0, 4)));
        world.answer.answer(LEADER, poll.id(), TimePollReply.nothingWorks());
        world.events.seen.clear();

        world.adjust.memberLeft(world.team, AMY);
        assertThat(world.polls.cellsOf(poll.id())).doesNotContainKey(AMY);
        assertThat(world.polls.find(poll.id()).orElseThrow().isOpen())
                .as("서연이 아직 고르지 않았다")
                .isTrue();

        world.adjust.memberLeft(world.team, BEN);
        world.adjust.memberLeft(world.team, BEN);

        TimePoll closed = world.polls.find(poll.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.ALL_ANSWERED);
        assertThat(world.polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .containsExactlyInAnyOrder(CREATOR, LEADER);
        assertThat(world.events.seen).containsExactly("allAnswered " + poll.id());
    }

    @Test
    void removesTheMemberFromAClosedPollToo() {
        TimePoll poll = world.created();
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_16, 18, 0, 4)));
        world.close.close(CREATOR, poll.id());
        world.events.seen.clear();

        world.adjust.memberLeft(world.team, AMY);

        assertThat(world.polls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .doesNotContain(AMY);
        assertThat(world.polls.cellsOf(poll.id())).doesNotContainKey(AMY);
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void cancelsThePollsOfACreatorWhoLeavesWithoutTellingAnyone() {
        TimePoll open = world.created();
        TimePoll closed = world.created();
        world.close.close(CREATOR, closed.id());
        world.events.seen.clear();

        world.adjust.memberLeft(world.team, CREATOR);

        assertThat(world.polls.find(open.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(world.polls.find(closed.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void cancelsEveryLivePollWhenTheTeamEnds() {
        TimePoll open = world.created();
        TimePoll closed = world.created();
        world.close.close(CREATOR, closed.id());
        TimePoll decided =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.answer.answer(AMY, decided.id(), TimePollReply.nothingWorks());
        world.decide.decide(
                CREATOR,
                decided.id(),
                TimePollWorld.OCT_15.atTime(18, 0).atZone(TimePollWorld.SEOUL).toOffsetDateTime(),
                null);
        world.events.seen.clear();

        world.adjust.teamEnded(world.team);

        assertThat(world.polls.find(open.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(world.polls.find(closed.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(world.polls.find(decided.id()).orElseThrow().status()).isEqualTo(TimePollStatus.DECIDED);
        assertThat(world.events.seen).isEmpty();
    }

    private static TimePoll withApplyOpen(TimePoll poll) {
        return new TimePoll(
                poll.id(),
                poll.teamId(),
                poll.createdBy(),
                poll.title(),
                poll.categoryType(),
                poll.audience(),
                false,
                poll.unit(),
                poll.dateMode(),
                poll.dates(),
                poll.rangeStart(),
                poll.rangeEnd(),
                poll.windowStart(),
                poll.windowEnd(),
                poll.durationMinutes(),
                poll.durationDays(),
                poll.timezone(),
                poll.deadlineAt(),
                poll.location(),
                poll.notes(),
                poll.reminderMinutesBeforeList(),
                poll.status(),
                poll.closeReason(),
                poll.closedAt(),
                poll.scheduleId(),
                poll.decidedAt(),
                poll.remindedAt(),
                poll.nudgedAt(),
                poll.createdAt(),
                poll.updatedAt());
    }
}
