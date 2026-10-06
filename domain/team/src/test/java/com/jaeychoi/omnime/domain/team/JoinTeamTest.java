package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.InviteDenialReason;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteGoneException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinBlockedReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.MyTeamState;
import com.jaeychoi.omnime.domain.team.join.TeamFullException;
import com.jaeychoi.omnime.domain.team.join.TeamInvitePreview;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

class JoinTeamTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void joinsRightAwayWithTheTokenOrTheTypedCodeWhenTheTeamLetsPeopleIn() {
        var created = world.team(owner, JoinPolicy.AUTO);
        UUID team = created.team().id();
        UUID friend = UUID.randomUUID();

        assertThat(world.join
                        .join(me, InviteKey.token(created.invite().token()))
                        .outcome())
                .isEqualTo(JoinOutcome.JOINED);
        assertThat(world.join
                        .join(
                                friend,
                                InviteKey.code(" " + created.invite().code().toLowerCase() + " "))
                        .outcome())
                .isEqualTo(JoinOutcome.JOINED);

        assertThat(world.teams.members(team))
                .extracting(TeamMember::userId)
                .containsExactlyInAnyOrder(owner, me, friend);
        assertThat(world.teams.read(team).orElseThrow().roleOf(me)).contains(TeamRole.MEMBER);
        assertThat(world.getInvite.get(owner, team).joinedCount()).isEqualTo(2);
        assertThat(world.join
                        .join(me, InviteKey.token(created.invite().token()))
                        .outcome())
                .isEqualTo(JoinOutcome.ALREADY_MEMBER);
    }

    @Test
    void leavesARequestWhenTheOwnerApprovesAndDoesNotLeaveASecond() {
        var created = world.team(owner, JoinPolicy.APPROVAL);
        InviteKey key = InviteKey.token(created.invite().token());

        var first = world.join.join(me, key);
        var again = world.join.join(me, key);

        assertThat(first.outcome()).isEqualTo(JoinOutcome.REQUESTED);
        assertThat(again.outcome()).isEqualTo(JoinOutcome.ALREADY_REQUESTED);
        assertThat(again.requestId()).isEqualTo(first.requestId());
        assertThat(world.resolve.resolve(me, key).myState()).isEqualTo(MyTeamState.PENDING);
        assertThat(world.teams.requests(created.team().id())).hasSize(1);
    }

    /** 미리보기는 그 모임의 앞으로 일정 수만 싣는다. 일정이 없으면 0이다. */
    @Test
    void previewsTheUpcomingScheduleCountOfTheTeam() {
        var busy = world.team(owner, JoinPolicy.APPROVAL);
        var quiet = world.team(owner, JoinPolicy.APPROVAL);
        world.schedules.openUpcoming(busy.team().id(), 3);

        assertThat(world.resolve
                        .resolve(me, InviteKey.token(busy.invite().token()))
                        .upcomingCount())
                .isEqualTo(3);
        assertThat(world.resolve
                        .resolve(me, InviteKey.token(quiet.invite().token()))
                        .upcomingCount())
                .isZero();
    }

    @Test
    void doesNotFindAnUnknownOrMalformedCode() {
        world.team(owner, JoinPolicy.AUTO);

        assertThatThrownBy(() -> world.join.join(me, InviteKey.code("AAAAAA")))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() -> world.resolve.resolve(me, InviteKey.code("O0I1")))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() -> world.join.join(me, InviteKey.token("")))
                .isInstanceOf(TeamInviteNotFoundException.class);
    }

    /** 막힘 이유는 꺼짐·기간 → 끝난 모임 → 못 들어오는 사람 → 꽉 참 → 내 모임 수 차례다. 앞의 것이 걸리면 뒤의 것은 보지 않는다. */
    @Test
    void reportsTheFirstBlockedReasonInOrder() {
        world.limits.put(owner, new TeamAllowance(5, 2));
        world.limits.put(me, new TeamAllowance(1, 10));
        var created = world.team(owner, JoinPolicy.AUTO);
        UUID team = created.team().id();
        world.team(me, JoinPolicy.AUTO);
        InviteKey key = InviteKey.token(created.invite().token());

        assertThat(world.resolve.resolve(me, key).blockedReason()).isEqualTo(JoinBlockedReason.TEAM_LIMIT);

        world.joinWithToken(UUID.randomUUID(), team);
        assertThat(world.resolve.resolve(me, key).blockedReason()).isEqualTo(JoinBlockedReason.TEAM_FULL);

        world.teams.locked(team, List.of(), locked -> {
            locked.deny(me, 1, InviteDenialReason.DECLINED, world.clock.instant());
            return true;
        });
        assertThat(world.resolve.resolve(me, key).blockedReason()).isEqualTo(JoinBlockedReason.DENIED);

        world.archive(team);
        assertThat(world.resolve.resolve(me, key).blockedReason()).isEqualTo(JoinBlockedReason.TEAM_ENDED);

        world.clock.advance(Duration.ofDays(7));
        TeamInvitePreview preview = world.resolve.resolve(me, key);
        assertThat(preview.blockedReason()).isEqualTo(JoinBlockedReason.INVITE_GONE);
        assertThat(preview.name()).isEqualTo("주말 등산");
        assertThat(preview.ownerId()).isEqualTo(owner);
        assertThat(preview.memberCount()).isEqualTo(2);
    }

    @Test
    void refusesToJoinWithTheErrorMatchingEachReason() {
        world.limits.put(owner, new TeamAllowance(5, 2));
        var created = world.team(owner, JoinPolicy.AUTO);
        UUID team = created.team().id();
        InviteKey key = InviteKey.token(created.invite().token());

        world.limits.put(me, new TeamAllowance(1, 10));
        world.team(me, JoinPolicy.AUTO);
        assertThatThrownBy(() -> world.join.join(me, key)).isInstanceOf(PlanLimitExceededException.class);

        world.joinWithToken(UUID.randomUUID(), team);
        assertThatThrownBy(() -> world.join.join(me, key)).isInstanceOf(TeamFullException.class);

        world.revoke.revoke(owner, team);
        assertThatThrownBy(() -> world.join.join(me, key))
                .isInstanceOfSatisfying(TeamInviteGoneException.class, gone -> assertThat(gone.reason())
                        .isEqualTo(TeamInviteGoneException.Reason.REVOKED));
    }

    @Test
    void retiresTheOldTokenAndCodeWhenTheOwnerRenewsTheInviteAndReenablesARevokedOne() {
        var created = world.team(owner, JoinPolicy.AUTO);
        UUID team = created.team().id();
        world.revoke.revoke(owner, team);
        assertThat(world.getInvite.get(owner, team).live()).isFalse();
        assertThat(world.getInvite.get(owner, team).issued()).isNull();

        IssuedTeamInvite renewed = world.renew.renew(owner, team).issued();

        assertThat(renewed.invite().generation()).isEqualTo(2);
        assertThat(renewed.invite().expiresAt()).isEqualTo(world.clock.instant().plus(Duration.ofDays(7)));
        assertThat(world.getInvite.get(owner, team).live()).isTrue();
        assertThatThrownBy(() ->
                        world.join.join(me, InviteKey.token(created.invite().token())))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() ->
                        world.join.join(me, InviteKey.code(created.invite().code())))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThat(world.join.join(me, InviteKey.code(renewed.code())).outcome())
                .isEqualTo(JoinOutcome.JOINED);
    }

    @Test
    void refusesADeniedPersonWithThatGenerationButLetsThemInWithARenewedInvite() {
        var created = world.team(owner, JoinPolicy.APPROVAL);
        UUID team = created.team().id();
        var request = world.join.join(me, InviteKey.token(created.invite().token()));
        world.decline.decline(owner, team, request.requestId());

        assertThatThrownBy(() ->
                        world.join.join(me, InviteKey.token(created.invite().token())))
                .isInstanceOf(TeamInviteDeniedException.class);

        String renewed = world.renew.renew(owner, team).issued().token();

        assertThat(world.join.join(me, InviteKey.token(renewed)).outcome()).isEqualTo(JoinOutcome.REQUESTED);
    }
}
