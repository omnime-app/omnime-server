package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestDecidedException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequestNotFoundException;

class JoinRequestTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void acceptingMakesTheRequesterAMemberWithTheGenerationTheyAppliedWith() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID request = world.joinWithToken(me, team).requestId();

        world.accept.accept(owner, team, request);

        assertThat(world.teams.members(team))
                .filteredOn(member -> member.userId().equals(me))
                .singleElement()
                .satisfies(member -> {
                    assertThat(member.role()).isEqualTo(TeamRole.MEMBER);
                    assertThat(member.joinedGeneration()).isEqualTo(1);
                });
        assertThat(world.teams.findRequest(request).orElseThrow().status()).isEqualTo(JoinRequestStatus.ACCEPTED);
        assertThatThrownBy(() -> world.accept.accept(owner, team, request))
                .isInstanceOf(TeamJoinRequestDecidedException.class);
    }

    @Test
    void keepsTheRequestWaitingWhenTheTeamIsFull() {
        world.limits.put(owner, new TeamAllowance(5, 2));
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID mine = world.joinWithToken(me, team).requestId();
        UUID theirs = world.joinWithToken(UUID.randomUUID(), team).requestId();
        world.accept.accept(owner, team, theirs);

        assertThatThrownBy(() -> world.accept.accept(owner, team, mine)).isInstanceOf(TeamFullException.class);

        assertThat(world.teams.findRequest(mine).orElseThrow().isPending()).isTrue();
    }

    @Test
    void onlyTheOwnerDecidesRequests() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID member = UUID.randomUUID();
        world.teams.locked(team, List.of(), locked -> {
            locked.addMember(TeamMember.joined(team, member, 1, world.clock.instant()));
            return true;
        });
        UUID request = world.joinWithToken(me, team).requestId();

        assertThatThrownBy(() -> world.accept.accept(member, team, request)).isInstanceOf(TeamOwnerOnlyException.class);
        assertThatThrownBy(() -> world.decline.decline(UUID.randomUUID(), team, request))
                .isInstanceOf(TeamNotFoundException.class);
    }

    @Test
    void decliningDeniesTheGenerationAppliedWithAndTheCurrentOne() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID request = world.joinWithToken(me, team).requestId();
        world.renew.renew(owner, team);

        world.decline.decline(owner, team, request);

        assertThat(world.teams.denial(team, me, 1)).contains(InviteDenialReason.DECLINED);
        assertThat(world.teams.denial(team, me, 2)).contains(InviteDenialReason.DECLINED);
        assertThat(world.teams.teamCountOf(me)).isZero();
    }

    @Test
    void cancelingOwnRequestFreesTheCountAndAllowsApplyingAgain() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID request = world.joinWithToken(me, team).requestId();

        assertThatThrownBy(() -> world.cancel.cancel(UUID.randomUUID(), request))
                .isInstanceOf(TeamJoinRequestNotFoundException.class);
        world.cancel.cancel(me, request);

        assertThat(world.teams.teamCountOf(me)).isZero();
        assertThat(world.teams.denial(team, me, 1)).isEmpty();
        assertThat(world.joinWithToken(me, team).outcome()).isEqualTo(JoinOutcome.REQUESTED);
        assertThatThrownBy(() -> world.cancel.cancel(me, request)).isInstanceOf(TeamJoinRequestDecidedException.class);
    }
}
