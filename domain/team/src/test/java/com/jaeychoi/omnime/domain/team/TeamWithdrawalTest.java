package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.view.BlockingTeam;
import com.jaeychoi.omnime.domain.team.view.ListTeamsBlockingWithdrawal;

/** 탈퇴를 막는 모임(진행·끝남은 막고 삭제 대기는 안 막는다)과 탈퇴 때 기다리던 가입 신청의 취소. */
class TeamWithdrawalTest {

    private final TeamWorld world = new TeamWorld();
    private final ListTeamsBlockingWithdrawal blocking = new ListTeamsBlockingWithdrawal(world.teams);
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @Test
    void activeAndArchivedTeamsBlockWithdrawalButPendingDeleteDoesNot() {
        UUID active = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID archived = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID deleted = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, active);
        world.joinWithToken(member, archived);
        world.joinWithToken(member, deleted);
        world.archive(archived);
        world.delete.delete(owner, deleted);

        assertThat(blocking.of(member))
                .extracting(b -> b.team().id(), BlockingTeam::role, BlockingTeam::memberCount)
                .containsExactly(tuple(active, TeamRole.MEMBER, 2), tuple(archived, TeamRole.MEMBER, 2));
        assertThat(blocking.of(owner))
                .extracting(BlockingTeam::role)
                .containsOnly(TeamRole.OWNER)
                .hasSize(2);
        assertThat(blocking.of(UUID.randomUUID())).isEmpty();
    }

    @Test
    void leavingLiftsTheBlock() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, team);

        world.leave.leave(member, team, Map.of());

        assertThat(blocking.of(member)).isEmpty();
    }

    @Test
    void cancelsEveryWaitingRequestOnceAndLeavesDecidedOnesAlone() {
        UUID first = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID second = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID accepted = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(member, first);
        world.joinWithToken(member, second);
        world.accept.accept(
                owner, accepted, world.joinWithToken(member, accepted).requestId());

        assertThat(world.cancel.cancelAllBy(member)).isEqualTo(2);
        assertThat(world.cancel.cancelAllBy(member)).as("여러 번 불러도 같다").isZero();

        assertThat(world.teams.requests(first)).extracting(r -> r.status()).containsExactly(JoinRequestStatus.CANCELED);
        assertThat(world.teams.requests(second))
                .extracting(r -> r.status())
                .containsExactly(JoinRequestStatus.CANCELED);
        assertThat(world.teams.requests(accepted))
                .extracting(r -> r.status())
                .containsExactly(JoinRequestStatus.ACCEPTED);
    }

    /** 숨긴 모임의 모임장은 막는다(재설계 PR-D, 설계 6절) — 막지 않으면 모임장 없는 모임이 남는다. 숨긴 모임의 멤버는 막지 않는다. */
    @Test
    void aHiddenTeamBlocksItsOwnerButNotItsMembers() {
        UUID shared = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID alone = world.team(member, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, shared);

        world.teams.hide(shared);
        world.teams.hide(alone);

        assertThat(blocking.of(owner))
                .extracting(found -> found.team().id(), BlockingTeam::role, BlockingTeam::memberCount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(shared, TeamRole.OWNER, 2));
        assertThat(blocking.of(member))
                .as("숨긴 모임의 멤버는 막지 않고, 혼자인 숨긴 모임의 모임장은 막는다")
                .extracting(found -> found.team().id())
                .containsExactly(alone);
    }
}
