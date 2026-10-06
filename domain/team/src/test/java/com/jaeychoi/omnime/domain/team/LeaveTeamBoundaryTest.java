package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.manage.LeftTeam;
import com.jaeychoi.omnime.domain.team.manage.OwnerCannotLeaveTeamException;

/**
 * 모임장 나가기의 경계값 — 멤버 수 2와 1. 멤버이 한 명이라도 남았으면(2명) 모임장은 나갈 수 없고, 혼자 남았으면(1명) 나가기가 곧
 * 삭제 대기다. 이 한 칸이 어긋나면 멤버만 남은 주인 없는 모임이 생기거나 혼자인 모임장이 영영 나가지 못한다.
 */
class LeaveTeamBoundaryTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();

    @Test
    void refusesAnOwnerWithExactlyOneOtherMember() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(UUID.randomUUID(), team);
        assertThat(world.teams.read(team).orElseThrow().memberCount()).isEqualTo(2);

        assertThatThrownBy(() -> world.leave.leave(owner, team, Map.of()))
                .isInstanceOf(OwnerCannotLeaveTeamException.class);
        assertThat(world.teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    void sendsTheTeamToPendingDeleteWhenTheOwnerIsAlone() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        LeftTeam left = world.leave.leave(owner, team, Map.of());

        assertThat(left.teamDeleted()).isTrue();
        assertThat(left.team().status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(left.team().purgeAt()).isEqualTo(world.clock.instant().plus(Team.RESTORE_WINDOW));
        assertThat(world.teams.read(team).orElseThrow().roleOf(owner))
                .as("되살리기 위해 모임장 줄은 남는다")
                .contains(TeamRole.OWNER);
    }

    /** 마지막 멤버이 나가 2 → 1이 되면 그때부터 모임장이 나갈 수 있다. */
    @Test
    void letsTheOwnerLeaveOnceTheLastMemberHasLeft() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID member = UUID.randomUUID();
        world.joinWithToken(member, team);
        world.leave.leave(member, team, Map.of());

        assertThat(world.leave.leave(owner, team, Map.of()).teamDeleted()).isTrue();
    }
}
