package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.manage.LeftTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamMemberNotFoundException;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules.Detached;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;

class KickAndTransferTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();
    private final UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

    @Test
    void kickingHandsSchedulesOverAutomaticallyAndDeniesTheJoinedAndCurrentGenerations() {
        world.joinWithToken(member, team);
        world.renew.renew(owner, team);

        world.kick.kick(owner, team, member);

        assertThat(world.teams.read(team).orElseThrow().roleOf(member)).isEmpty();
        assertThat(world.schedules.detached())
                .containsExactly(new Detached(team, member, ScheduleManagers.automatic()));
        assertThat(world.teams.denial(team, member, 1)).contains(InviteDenialReason.KICKED);
        assertThat(world.teams.denial(team, member, 2)).contains(InviteDenialReason.KICKED);
        assertThatThrownBy(() -> world.joinWithToken(member, team)).isInstanceOf(TeamInviteDeniedException.class);

        world.renew.renew(owner, team);
        assertThat(world.joinWithToken(member, team).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    @Test
    void cannotKickTheOwnerOrAStranger() {
        assertThatThrownBy(() -> world.kick.kick(owner, team, owner)).isInstanceOf(InvalidTeamException.class);
        assertThatThrownBy(() -> world.kick.kick(owner, team, UUID.randomUUID()))
                .isInstanceOf(TeamMemberNotFoundException.class);
    }

    @Test
    void transferringKeepsExactlyOneOwnerAndLetsTheOldOwnerLeave() {
        world.joinWithToken(member, team);

        world.transfer.transfer(owner, team, member);

        TeamState state = world.teams.read(team).orElseThrow();
        assertThat(state.ownerId()).isEqualTo(member);
        assertThat(state.members()).filteredOn(m -> m.role() == TeamRole.OWNER).hasSize(1);
        assertThat(state.members().getFirst().userId()).isEqualTo(member);
        assertThatThrownBy(() -> world.kick.kick(owner, team, member)).isInstanceOf(TeamOwnerOnlyException.class);

        LeftTeam left = world.leave.leave(owner, team, Map.of());

        assertThat(left.teamDeleted()).isFalse();
        assertThat(world.teams.members(team)).extracting(TeamMember::userId).containsExactly(member);
    }

    @Test
    void cannotTransferToSomeoneOutsideTheTeam() {
        assertThatThrownBy(() -> world.transfer.transfer(owner, team, UUID.randomUUID()))
                .isInstanceOf(TeamMemberNotFoundException.class);
        assertThatThrownBy(() -> world.transfer.transfer(owner, team, owner)).isInstanceOf(InvalidTeamException.class);
    }
}
