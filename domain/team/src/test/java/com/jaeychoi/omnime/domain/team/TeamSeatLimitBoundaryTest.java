package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinBlockedReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.manage.EditedTeam;

/**
 * 모임 하나의 멤버 자리(무료 10명, 모임장 포함)의 경계값. 9명이면 마지막 한 자리가 열려 있고 10명이면 바로 들어오기·신청·받기가 모두
 * {@code TEAM_FULL}로 닫혀야 한다. 기다리는 신청은 자리를 차지하지 않는다 — 9명 + 신청 5개여도 자리는 하나다.
 *
 * <p>자리는 <b>모임장의</b> 요금제로 잰다. 들어오는 사람의 한도가 크다고 자리가 늘지 않고, 모임장의 한도가 크면 11번째도 들어온다.
 */
class TeamSeatLimitBoundaryTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();

    /** 9명이면 바로 들어와 10명이 된다. 여기서 막히면 10명 모임이 9명에서 멈춘다. */
    @Test
    void letsTheTenthPersonJoinAtNine() {
        UUID team = teamWith(JoinPolicy.AUTO, 9);

        assertThat(world.joinWithToken(UUID.randomUUID(), team).outcome()).isEqualTo(JoinOutcome.JOINED);
        assertThat(memberCount(team)).isEqualTo(10);
    }

    @Test
    void refusesTheEleventhPersonAtTenAndLeavesNoTrace() {
        UUID team = teamWith(JoinPolicy.AUTO, 10);

        assertThatThrownBy(() -> world.joinWithToken(UUID.randomUUID(), team)).isInstanceOf(TeamFullException.class);
        assertThat(memberCount(team)).as("자리는 10에서 늘지 않는다").isEqualTo(10);
    }

    /** 9명인 신청 모임에는 신청을 남길 수 있고, 10명이면 신청도 막는다 — 받을 수 없는 신청을 남기지 않는다. */
    @Test
    void takesARequestAtNineButRefusesItAtTen() {
        UUID team = teamWith(JoinPolicy.APPROVAL, 9);

        assertThat(world.joinWithToken(UUID.randomUUID(), team).outcome()).isEqualTo(JoinOutcome.REQUESTED);

        acceptAllPending(team);
        assertThat(memberCount(team)).isEqualTo(10);

        assertThatThrownBy(() -> world.joinWithToken(UUID.randomUUID(), team)).isInstanceOf(TeamFullException.class);
        assertThat(world.teams.read(team).orElseThrow().pendingRequests())
                .as("꽉 찬 모임에는 신청이 남지 않는다")
                .isEmpty();
    }

    /** 9명 + 신청 5개 — 신청은 자리를 차지하지 않으므로 여섯 번째 신청도 받고, 받기는 딱 한 명까지만 된다. */
    @Test
    void neverCountsPendingRequestsTowardTheTenSoExactlyOneCanBeAccepted() {
        UUID team = teamWith(JoinPolicy.APPROVAL, 9);
        for (int i = 0; i < 5; i++) {
            world.joinWithToken(UUID.randomUUID(), team);
        }

        assertThat(world.joinWithToken(UUID.randomUUID(), team).outcome())
                .as("신청 5개가 있어도 9명이면 한 자리가 비어 있다")
                .isEqualTo(JoinOutcome.REQUESTED);
        List<TeamJoinRequest> pending = world.teams.read(team).orElseThrow().pendingRequests();
        assertThat(pending).hasSize(6);

        world.accept.accept(owner, team, pending.get(0).id());

        assertThat(memberCount(team)).isEqualTo(10);
        UUID secondRequest = pending.get(1).id();
        assertThatThrownBy(() -> world.accept.accept(owner, team, secondRequest))
                .isInstanceOf(TeamFullException.class);
        assertThat(world.teams.findRequest(secondRequest).orElseThrow())
                .as("꽉 차서 못 받은 신청은 기다리는 채로 남는다")
                .satisfies(request -> {
                    assertThat(request.status()).isEqualTo(JoinRequestStatus.PENDING);
                    assertThat(request.decidedAt()).isNull();
                });
        assertThat(memberCount(team)).isEqualTo(10);
    }

    /**
     * 신청을 받아 "바로"로 바꾸며 기다리던 신청을 받을 때도 같은 자리에서 멈춘다. 8명 + 신청 3개면 신청한 차례로 둘만 받고 셋째는
     * 기다리는 채로 남는다.
     */
    @Test
    void acceptsWaitingRequestsOnOpeningTheDoorOnlyUpToTheLastSeat() {
        UUID team = teamWith(JoinPolicy.APPROVAL, 8);
        List<UUID> applicants = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            UUID applicant = UUID.randomUUID();
            applicants.add(applicant);
            world.joinWithToken(applicant, team);
        }
        Team current = world.teams.team(team);

        EditedTeam edited = world.edit.edit(owner, team, current.version(), TeamFixtures.draft(JoinPolicy.AUTO), true);

        assertThat(edited.acceptedUserIds()).containsExactly(applicants.get(0), applicants.get(1));
        assertThat(memberCount(team)).isEqualTo(10);
        assertThat(world.teams.read(team).orElseThrow().pendingRequestOf(applicants.get(2)))
                .as("자리가 없어 못 받은 신청은 남는다")
                .isPresent();
    }

    /** 들어오는 사람의 한도가 50이어도 자리는 모임장의 10이다. */
    @Test
    void ignoresTheJoinersBiggerPlan() {
        UUID team = teamWith(JoinPolicy.AUTO, 10);
        UUID rich = UUID.randomUUID();
        world.limits.put(rich, new TeamAllowance(5, 50));

        assertThatThrownBy(() -> world.joinWithToken(rich, team)).isInstanceOf(TeamFullException.class);
    }

    /** 모임장의 한도가 11이면 무료 사용자도 11번째로 들어온다 — 자리는 모임장의 요금제가 정한다. */
    @Test
    void opensAnEleventhSeatWhenTheOwnersPlanAllowsIt() {
        world.limits.put(owner, new TeamAllowance(5, 11));
        UUID team = teamWith(JoinPolicy.AUTO, 10);

        assertThat(world.joinWithToken(UUID.randomUUID(), team).outcome()).isEqualTo(JoinOutcome.JOINED);
        assertThatThrownBy(() -> world.joinWithToken(UUID.randomUUID(), team)).isInstanceOf(TeamFullException.class);
    }

    /** 모임장의 초대 화면이 보여 주는 남은 자리 — 9명이면 1, 10명이면 0이다. */
    @Test
    void showsOneSeatLeftAtNineAndNoneAtTen() {
        UUID team = teamWith(JoinPolicy.AUTO, 9);

        assertThat(world.getInvite.get(owner, team).seatsLeft()).isEqualTo(1);

        world.joinWithToken(UUID.randomUUID(), team);

        assertThat(world.getInvite.get(owner, team).seatsLeft()).isZero();
    }

    /**
     * 자리도 다 차고 내 모임 수도 한도면 미리보기는 {@code TEAM_FULL}을 싣는다(고정) — 까닭은 정해진 차례로 하나만 보인다. 자리가
     * 없으면 내 모임을 정리해도 들어갈 수 없으니 더 앞선 까닭이다.
     */
    @Test
    void reportsTeamFullBeforeTeamLimitWhenBothApply() {
        UUID team = teamWith(JoinPolicy.AUTO, 10);
        UUID me = UUID.randomUUID();
        for (int i = 0; i < 5; i++) {
            world.team(me, JoinPolicy.AUTO);
        }
        String token = world.teams
                .read(team)
                .orElseThrow()
                .revealInvite()
                .orElseThrow()
                .token();

        assertThat(world.resolve.resolve(me, InviteKey.token(token)).blockedReason())
                .isEqualTo(JoinBlockedReason.TEAM_FULL);
        assertThat(world.resolve.resolve(me, InviteKey.token(token)).maxMembers())
                .as("자리 수는 보는 사람이 아니라 모임장의 요금제다")
                .isEqualTo(10);
        assertThatThrownBy(() -> world.join.join(me, InviteKey.token(token))).isInstanceOf(TeamFullException.class);
    }

    /** 모임장을 포함해 {@code members}명인 모임. 신청 모임이면 신청을 받아 채운다. */
    private UUID teamWith(JoinPolicy policy, int members) {
        UUID team = world.team(owner, policy).team().id();
        for (int i = 1; i < members; i++) {
            world.joinWithToken(UUID.randomUUID(), team);
        }
        if (policy == JoinPolicy.APPROVAL) {
            acceptAllPending(team);
        }
        assertThat(memberCount(team)).isEqualTo(members);
        return team;
    }

    private void acceptAllPending(UUID team) {
        for (TeamJoinRequest request : world.teams.read(team).orElseThrow().pendingRequests()) {
            world.accept.accept(owner, team, request.id());
        }
    }

    private int memberCount(UUID team) {
        return world.teams.read(team).orElseThrow().memberCount();
    }
}
