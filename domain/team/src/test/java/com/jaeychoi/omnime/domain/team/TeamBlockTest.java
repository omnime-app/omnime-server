package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.block.BlockedPairTeam;
import com.jaeychoi.omnime.domain.team.block.BlockedPairTeams;
import com.jaeychoi.omnime.domain.team.invite.InviteBlocks;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.invite.TeamOwnerBlockedException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinBlockedReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.join.ResolveTeamInvite;
import com.jaeychoi.omnime.domain.team.schedule.RecordingTeamSchedules.Detached;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;

/** 차단과 모임 — 내보내기·나가기(M1·M2), 기다리는 신청 지우기(M4), 초대 링크(L1·L2·L3). 상대에게는 아무것도 알리지 않는다. */
class TeamBlockTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID me = UUID.randomUUID();
    private final UUID them = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();
    private final Set<List<UUID>> blocked = new HashSet<>();
    private final InviteBlocks blocks = (blocker, target) -> blocked.contains(List.of(blocker, target));
    private final ResolveTeamInvite resolve = new ResolveTeamInvite(
            world.teams,
            world.allowances,
            TeamFixtures.DIGEST,
            world.codeAttempts,
            world.schedules,
            blocks,
            world.clock);
    private final JoinTeam join = new JoinTeam(
            world.teams,
            world.allowances,
            TeamFixtures.DIGEST,
            world.codeAttempts,
            world.events,
            world.schedules,
            blocks,
            world.clock);
    private final BlockedPairTeams pair = new BlockedPairTeams(world.teams, world.schedules, world.clock);

    @Test
    void listsTheTeamsIOwnWithThemAndTheTeamsTheyOwnWithMe() {
        UUID mine = world.team(me, JoinPolicy.AUTO).team().id();
        UUID theirs = world.team(them, JoinPolicy.AUTO).team().id();
        UUID thirdParty = world.team(stranger, JoinPolicy.AUTO).team().id();
        world.joinWithToken(them, mine);
        world.joinWithToken(me, theirs);
        world.joinWithToken(me, thirdParty);
        world.joinWithToken(them, thirdParty);

        assertThat(pair.ownedWithMember(me, them))
                .extracting(BlockedPairTeam::teamId)
                .containsExactly(mine);
        assertThat(pair.joinedOwnedBy(me, them))
                .extracting(BlockedPairTeam::teamId)
                .containsExactly(theirs);
    }

    /** M1 — 내보내도 "내보내졌어요"가 가지 않는다. 일정은 내보내기와 같이 넘어간다. */
    @Test
    void kicksSilentlyAndLeavesWithAutomaticHandover() {
        UUID mine = world.team(me, JoinPolicy.AUTO).team().id();
        UUID theirs = world.team(them, JoinPolicy.AUTO).team().id();
        world.joinWithToken(them, mine);
        world.joinWithToken(me, theirs);
        world.events.clear();

        pair.part(me, them, Set.of(mine), Set.of(theirs));

        assertThat(world.teams.read(mine).orElseThrow().roleOf(them)).isEmpty();
        assertThat(world.teams.read(theirs).orElseThrow().roleOf(me)).isEmpty();
        assertThat(world.schedules.detached())
                .contains(
                        new Detached(mine, them, ScheduleManagers.automatic()),
                        new Detached(theirs, me, ScheduleManagers.automatic()));
        assertThat(world.events.events()).isEmpty();
    }

    /** B4·B6 — 고르지 않으면 멤버로 남는다. */
    @Test
    void keepsMembershipWhenNothingIsChosen() {
        UUID mine = world.team(me, JoinPolicy.AUTO).team().id();
        world.joinWithToken(them, mine);

        pair.part(me, them, Set.of(), Set.of());

        assertThat(world.teams.read(mine).orElseThrow().roleOf(them)).contains(TeamRole.MEMBER);
    }

    /** M4 — 상대가 내 모임에 남긴 신청과 내가 상대 모임에 남긴 신청이 거절이 아니라 취소로 닫힌다. 아무에게도 알리지 않는다. */
    @Test
    void dropsPendingJoinRequestsBetweenUsBothWays() {
        UUID mine = world.team(me, JoinPolicy.APPROVAL).team().id();
        UUID theirs = world.team(them, JoinPolicy.APPROVAL).team().id();
        UUID thirdParty = world.team(stranger, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(them, mine);
        world.joinWithToken(me, theirs);
        world.joinWithToken(them, thirdParty);
        world.events.clear();

        pair.part(me, them, Set.of(), Set.of());

        assertThat(world.teams.read(mine).orElseThrow().pendingRequests()).isEmpty();
        assertThat(world.teams.read(theirs).orElseThrow().pendingRequests()).isEmpty();
        assertThat(world.teams.read(thirdParty).orElseThrow().pendingRequests()).hasSize(1);
        assertThat(world.teams.pendingRequestsBy(them))
                .singleElement()
                .satisfies(request -> assertThat(request.teamId()).isEqualTo(thirdParty));
        assertThat(world.events.events()).isEmpty();
    }

    /** L1 — 내가 차단한 사람에게 내 모임 초대는 없는 초대다. 미리보기도 주지 않는다. */
    @Test
    void myInviteDoesNotExistForSomeoneIBlocked() {
        UUID mine = world.team(me, JoinPolicy.AUTO).team().id();
        blocked.add(List.of(me, them));
        InviteKey key = InviteKey.token(tokenOf(mine));

        assertThatThrownBy(() -> resolve.resolve(them, key)).isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() -> join.join(them, key)).isInstanceOf(TeamInviteNotFoundException.class);
        assertThat(world.teams.read(mine).orElseThrow().roleOf(them)).isEmpty();
    }

    /** L3 — 내가 차단한 사람의 모임에는 사실대로 막는다. 미리보기는 까닭을 싣는다. */
    @Test
    void theirInviteSaysTheOwnerIsBlockedToMe() {
        UUID theirs = world.team(them, JoinPolicy.AUTO).team().id();
        blocked.add(List.of(me, them));
        InviteKey key = InviteKey.token(tokenOf(theirs));

        assertThat(resolve.resolve(me, key).blockedReason()).isEqualTo(JoinBlockedReason.TEAM_OWNER_BLOCKED);
        assertThatThrownBy(() -> join.join(me, key)).isInstanceOf(TeamOwnerBlockedException.class);
    }

    /** L2·L5 — 제3자의 모임은 차단과 상관없이 들어갈 수 있다. */
    @Test
    void aThirdPartyTeamIsNotAffected() {
        UUID thirdParty = world.team(stranger, JoinPolicy.AUTO).team().id();
        blocked.add(List.of(me, them));
        blocked.add(List.of(them, me));
        InviteKey key = InviteKey.token(tokenOf(thirdParty));

        assertThat(resolve.resolve(them, key).blockedReason()).isNull();
        assertThat(join.join(them, key).outcome()).isEqualTo(JoinOutcome.JOINED);
        assertThat(join.join(me, key).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    private String tokenOf(UUID teamId) {
        return world.teams
                .read(teamId)
                .orElseThrow()
                .revealInvite()
                .orElseThrow()
                .token();
    }
}
