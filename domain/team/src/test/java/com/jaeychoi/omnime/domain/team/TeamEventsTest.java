package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.manage.OwnerCannotLeaveTeamException;
import com.jaeychoi.omnime.domain.team.manage.TeamHasUpcomingSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamMemberNotFoundException;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 유스케이스가 알릴 일을 알리는지, 막힌 길에서는 아무것도 알리지 않는지. 무엇을 보낼지는 {@code app:api}의 몫이다. */
class TeamEventsTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Test
    void tellsTheOwnerAboutARequestAndTheRequesterAboutTheDecision() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID mine = world.joinWithToken(me, team).requestId();
        UUID theirs = world.joinWithToken(other, team).requestId();

        world.accept.accept(owner, team, mine);
        world.decline.decline(owner, team, theirs);

        assertThat(world.events.events())
                .containsExactly(
                        "joinRequested:" + owner + "<" + me,
                        "joinRequested:" + owner + "<" + other,
                        "joinApproved:" + me,
                        "joinDeclined:" + other);
    }

    @Test
    void tellsTheOwnerWhenSomeoneJoinsDirectlyButNotWhenTheyWereAlreadyIn() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        world.joinWithToken(me, team);
        world.joinWithToken(me, team);

        assertThat(world.events.events()).containsExactly("memberJoined:" + owner + "<" + me);
    }

    @Test
    void saysNothingWhenAcceptingFailsOrTheRequestWasAlreadyDecided() {
        world.limits.put(owner, new TeamAllowance(5, 2));
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID mine = world.joinWithToken(me, team).requestId();
        UUID theirs = world.joinWithToken(other, team).requestId();
        world.accept.accept(owner, team, theirs);
        world.events.clear();

        assertThatThrownBy(() -> world.accept.accept(owner, team, mine)).isInstanceOf(TeamFullException.class);
        assertThatThrownBy(() -> world.decline.decline(owner, team, theirs)).isInstanceOf(RuntimeException.class);

        assertThat(world.events.events()).isEmpty();
    }

    @Test
    void tellsEachRequesterAcceptedWhileOpeningTheDoor() {
        world.limits.put(owner, new TeamAllowance(5, 2));
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();
        world.joinWithToken(me, team.id());
        world.joinWithToken(other, team.id());
        world.events.clear();

        world.edit.edit(owner, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.AUTO), true);

        assertThat(world.events.events()).containsExactly("joinApproved:" + me);
    }

    @Test
    void tellsTheKickedMemberAndTheNewOwnerButNotOnFailure() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);
        world.joinWithToken(other, team);
        world.events.clear();

        assertThatThrownBy(() -> world.kick.kick(owner, team, UUID.randomUUID()))
                .isInstanceOf(TeamMemberNotFoundException.class);
        assertThatThrownBy(() -> world.transfer.transfer(owner, team, owner)).isInstanceOf(InvalidTeamException.class);
        world.kick.kick(owner, team, me);
        world.transfer.transfer(owner, team, other);

        assertThat(world.events.events()).containsExactly("memberRemoved:" + me, "ownerChanged:" + other);
    }

    @Test
    void deletingTellsEveryMemberAndEveryWaitingRequester() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.accept.accept(owner, team, world.joinWithToken(me, team).requestId());
        world.joinWithToken(other, team);
        world.events.clear();

        world.delete.delete(owner, team);

        assertThat(world.events.events())
                .containsExactly("joinDeclined:" + other, "deleted:" + owner + ">" + owner + "," + me);
    }

    @Test
    void refusedDeletionSaysNothing() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);
        world.schedules.upcoming(team, new UpcomingTeamSchedule(UUID.randomUUID(), "회고", Instant.now(), owner));
        world.events.clear();

        assertThatThrownBy(() -> world.delete.delete(owner, team))
                .isInstanceOf(TeamHasUpcomingSchedulesException.class);

        assertThat(world.events.events()).isEmpty();
    }

    /** 혼자 남은 모임장이 나가면 삭제를 알릴 멤버은 없다 — 기다리던 신청자에게 거절만 간다. */
    @Test
    void aLoneOwnerLeavingOnlyTellsTheWaitingRequesters() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, team);
        world.events.clear();

        world.leave.leave(owner, team, Map.of());

        assertThat(world.events.events()).containsExactly("joinDeclined:" + me);
    }

    @Test
    void anOwnerWhoCannotLeaveSaysNothing() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);
        world.events.clear();

        assertThatThrownBy(() -> world.leave.leave(owner, team, Map.of()))
                .isInstanceOf(OwnerCannotLeaveTeamException.class);
        world.leave.leave(me, team, Map.of());

        assertThat(world.events.events()).isEmpty();
    }

    @Test
    void restoringTellsReturningMembersAndThoseLeftOutSeparately() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);
        world.joinWithToken(other, team);
        world.limits.put(me, new TeamAllowance(1, 10));
        world.delete.delete(owner, team);
        world.joinWithToken(
                me, world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id());
        world.events.clear();

        world.restore.restore(owner, team);

        assertThat(world.events.events())
                .containsExactly("restored:" + owner + ">" + owner + "," + other, "restoreExcluded:" + me);
    }

    @Test
    void restoringWithEveryoneBackSendsNoExclusionAndARefusedRestoreSaysNothing() {
        world.limits.put(owner, new TeamAllowance(1, 10));
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);
        world.delete.delete(owner, team);
        world.events.clear();

        world.restore.restore(owner, team);

        assertThat(world.events.events()).containsExactly("restored:" + owner + ">" + owner + "," + me);

        world.delete.delete(owner, team);
        world.team(owner, JoinPolicy.AUTO);
        world.events.clear();

        assertThatThrownBy(() -> world.restore.restore(owner, team)).isInstanceOf(PlanLimitExceededException.class);
        assertThat(world.events.events()).isEmpty();
    }
}
