package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/** 세는 규칙 — 내 모임 수는 진행·끝난 모임과 기다리는 신청, 팀원 수는 팀원 줄만. 삭제 대기는 어디에도 세지 않는다. */
class TeamCountingTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID me = UUID.randomUUID();

    @Test
    void countsActiveAndArchivedMembershipsAndPendingRequestsButNotPendingDeleteTeams() {
        UUID active = world.team(me, JoinPolicy.AUTO).team().id();
        UUID archived = world.team(me, JoinPolicy.AUTO).team().id();
        world.archive(archived);
        UUID deleted = world.team(me, JoinPolicy.AUTO).team().id();
        world.delete.delete(me, deleted);
        UUID applied = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();

        assertThat(world.joinWithToken(me, applied).outcome()).isEqualTo(JoinOutcome.REQUESTED);

        assertThat(world.teams.teamCountOf(me)).isEqualTo(3);
        assertThat(world.teams.read(active).orElseThrow().teamCountOf(me)).isEqualTo(3);
    }

    @Test
    void doesNotCountARequestToATeamThatIsNoLongerActive() {
        UUID owner = UUID.randomUUID();
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, team);

        world.archive(team);

        assertThat(world.teams.teamCountOf(me)).isZero();
    }

    @Test
    void refusesToCreateOrApplyOnceTheMyTeamLimitIsReachedCountingPendingRequests() {
        world.limits.put(me, new TeamAllowance(2, 10));
        world.team(me, JoinPolicy.AUTO);
        UUID other = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, other);
        UUID third = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();

        assertThatThrownBy(() -> world.team(me, JoinPolicy.AUTO))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, failure -> assertThat(failure.limit())
                        .isEqualTo(PlanLimit.TEAM_LIMIT));
        assertThatThrownBy(() -> world.joinWithToken(me, third)).isInstanceOf(PlanLimitExceededException.class);
    }

    @Test
    void pendingRequestsTakeNoSeatButApplyingToAFullTeamIsRefused() {
        UUID owner = UUID.randomUUID();
        world.limits.put(owner, new TeamAllowance(5, 2));
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        world.joinWithToken(first, team);
        world.joinWithToken(second, team);

        assertThat(world.teams.read(team).orElseThrow().memberCount()).isEqualTo(1);

        UUID firstRequest = world.teams.requests(team).getFirst().id();
        world.accept.accept(owner, team, firstRequest);

        assertThat(world.teams.read(team).orElseThrow().memberCount()).isEqualTo(2);
        assertThatThrownBy(() -> world.joinWithToken(UUID.randomUUID(), team)).isInstanceOf(TeamFullException.class);
    }

    @Test
    void measuresSeatsByTheOwnersPlanNotTheJoiners() {
        UUID owner = UUID.randomUUID();
        world.limits.put(owner, new TeamAllowance(5, 2));
        UUID joiner = UUID.randomUUID();
        world.limits.put(joiner, new TeamAllowance(5, 50));
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(UUID.randomUUID(), team);

        assertThatThrownBy(() -> world.joinWithToken(joiner, team)).isInstanceOf(TeamFullException.class);
    }
}
