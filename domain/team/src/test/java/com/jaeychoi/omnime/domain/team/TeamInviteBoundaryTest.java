package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.OwnedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteDeniedException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteGoneException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinBlockedReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinedTeam;

/**
 * 초대의 경계값 — 7일 고정 기간의 끝, 끄기와 새로 만들기, 회차로 가르는 "이 초대로는 못 들어옴", 가입 신청이 한 사람에 하나라는 것.
 *
 * <p>기간의 끝은 {@code expiresAt}<b>에 닿는 순간</b> 끝난 것으로 고정한다({@code expiresAt.isAfter(now)}가 살아 있음). 1나노초
 * 전까지는 들어올 수 있다.
 */
class TeamInviteBoundaryTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();

    @Test
    void joinsOneNanosecondBeforeTheInviteExpires() {
        CreatedInvite created = autoTeam();
        moveTo(created.invite().expiresAt().minusNanos(1));

        assertThat(joinWith(friend, created.token()).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    @Test
    void joinsOneSecondBeforeTheInviteExpires() {
        CreatedInvite created = autoTeam();
        moveTo(created.invite().expiresAt().minusSeconds(1));

        assertThat(joinWith(friend, created.token()).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    /** 기간은 {@code issuedAt + 7일}이고, 그 시각에 닿으면 이미 끝났다(고정). */
    @Test
    void treatsTheExactExpiryInstantAsExpired() {
        CreatedInvite created = autoTeam();
        assertThat(created.invite().expiresAt())
                .isEqualTo(created.invite().issuedAt().plus(Duration.ofDays(7)));
        moveTo(created.invite().expiresAt());

        assertThatThrownBy(() -> joinWith(friend, created.token()))
                .isInstanceOfSatisfying(TeamInviteGoneException.class, gone -> assertThat(gone.reason())
                        .isEqualTo(TeamInviteGoneException.Reason.EXPIRED));
        assertThat(world.resolve
                        .resolve(friend, InviteKey.token(created.token()))
                        .blockedReason())
                .as("미리보기도 같은 순간에 끝났다고 본다")
                .isEqualTo(JoinBlockedReason.INVITE_GONE);
        assertThat(world.getInvite.get(owner, created.teamId()).live())
                .as("모임장 화면도 같은 순간에 꺼진다")
                .isFalse();
    }

    @Test
    void refusesOneSecondAfterTheInviteExpires() {
        CreatedInvite created = autoTeam();
        moveTo(created.invite().expiresAt().plusSeconds(1));

        assertThatThrownBy(() -> joinWith(friend, created.token())).isInstanceOf(TeamInviteGoneException.class);
        assertThat(world.teams.read(created.teamId()).orElseThrow().memberCount())
                .isEqualTo(1);
    }

    /** 끈 초대는 기간 안이어도 끝났다. 끈 것을 기간보다 먼저 본다. */
    @Test
    void refusesARevokedInviteEvenWellInsideItsSevenDays() {
        CreatedInvite created = autoTeam();
        world.revoke.revoke(owner, created.teamId());

        assertThatThrownBy(() -> joinWith(friend, created.token()))
                .isInstanceOfSatisfying(TeamInviteGoneException.class, gone -> assertThat(gone.reason())
                        .isEqualTo(TeamInviteGoneException.Reason.REVOKED));
    }

    /**
     * 새로 만들면 꺼진·끝난 초대가 다시 켜지고, 회차가 1 오르고, 기간은 만든 순간부터 다시 7일이다. 이전 토큰·코드는 그 순간 "없는
     * 초대"(404)다 — "끝났어요"(410)가 아니다.
     */
    @Test
    void renewingRevivesARevokedExpiredInviteWithTheNextGenerationAndKillsTheOldKeys() {
        CreatedInvite created = autoTeam();
        world.revoke.revoke(owner, created.teamId());
        moveTo(created.invite().expiresAt().plusSeconds(1));

        OwnedTeamInvite renewed = world.renew.renew(owner, created.teamId());

        Instant renewedAt = world.clock.instant();
        assertThat(renewed.live()).isTrue();
        assertThat(renewed.invite().generation()).isEqualTo(created.invite().generation() + 1);
        assertThat(renewed.invite().issuedAt()).isEqualTo(renewedAt);
        assertThat(renewed.invite().expiresAt()).isEqualTo(renewedAt.plus(TeamInvite.VALIDITY));
        assertThat(renewed.invite().revokedAt()).isNull();
        assertThatThrownBy(() -> joinWith(friend, created.token())).isInstanceOf(TeamInviteNotFoundException.class);
        assertThatThrownBy(() -> world.join.join(friend, InviteKey.code(created.code())))
                .isInstanceOf(TeamInviteNotFoundException.class);
        assertThat(joinWith(friend, renewed.issued().token()).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    /** 새로 만들 때마다 정확히 1씩 오른다. */
    @Test
    void incrementsTheGenerationByExactlyOnePerRenewal() {
        CreatedInvite created = autoTeam();

        assertThat(created.invite().generation()).isEqualTo(1);
        assertThat(world.renew.renew(owner, created.teamId()).invite().generation())
                .isEqualTo(2);
        assertThat(world.renew.renew(owner, created.teamId()).invite().generation())
                .isEqualTo(3);
    }

    /** 내보낸 사람은 그 회차로는 막히고, 회차가 하나 오르면 들어온다. */
    @Test
    void blocksAKickedMemberOnTheirGenerationButLetsThemInOnTheNext() {
        CreatedInvite created = autoTeam();
        joinWith(friend, created.token());
        world.kick.kick(owner, created.teamId(), friend);

        assertThatThrownBy(() -> joinWith(friend, created.token())).isInstanceOf(TeamInviteDeniedException.class);

        String next = world.renew.renew(owner, created.teamId()).issued().token();

        assertThat(joinWith(friend, next).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    /**
     * 1회차로 들어온 사람을 2회차 때 내보내면 1과 2 둘 다 막힌다 — 들어온 회차만 막으면 지금 돌고 있는 2회차 링크로 바로 돌아온다. 3회차로는
     * 들어온다.
     */
    @Test
    void blocksAKickedMemberOnBothTheirJoinGenerationAndTheCurrentOne() {
        CreatedInvite created = autoTeam();
        joinWith(friend, created.token());
        String second = world.renew.renew(owner, created.teamId()).issued().token();
        world.kick.kick(owner, created.teamId(), friend);

        assertThat(world.teams.denial(created.teamId(), friend, 1)).isPresent();
        assertThat(world.teams.denial(created.teamId(), friend, 2)).isPresent();
        assertThatThrownBy(() -> joinWith(friend, second)).isInstanceOf(TeamInviteDeniedException.class);

        String third = world.renew.renew(owner, created.teamId()).issued().token();

        assertThat(world.teams.denial(created.teamId(), friend, 3)).isEmpty();
        assertThat(joinWith(friend, third).outcome()).isEqualTo(JoinOutcome.JOINED);
    }

    /** 1회차로 신청하고 2회차 때 거절되면 1·2 둘 다 막히고 3회차로는 다시 신청할 수 있다. */
    @Test
    void blocksADeclinedApplicantOnTheRequestGenerationAndTheCurrentOne() {
        CreatedInvite created = approvalTeam();
        UUID requestId = joinWith(friend, created.token()).requestId();
        String second = world.renew.renew(owner, created.teamId()).issued().token();
        world.decline.decline(owner, created.teamId(), requestId);

        assertThatThrownBy(() -> joinWith(friend, second)).isInstanceOf(TeamInviteDeniedException.class);

        String third = world.renew.renew(owner, created.teamId()).issued().token();

        assertThat(joinWith(friend, third).outcome()).isEqualTo(JoinOutcome.REQUESTED);
    }

    /** 기다리는 중에 다시 신청하면 새 신청을 만들지 않고 이미 있는 신청을 돌려준다. */
    @Test
    void answersASecondApplicationWhilePendingWithTheSameRequest() {
        CreatedInvite created = approvalTeam();
        JoinedTeam first = joinWith(friend, created.token());

        JoinedTeam second = joinWith(friend, created.token());

        assertThat(second.outcome()).isEqualTo(JoinOutcome.ALREADY_REQUESTED);
        assertThat(second.requestId()).isEqualTo(first.requestId());
        assertThat(world.teams.requests(created.teamId())).hasSize(1);
    }

    /** 취소는 막지 않는다 — 같은 회차로 다시 신청할 수 있고 새 신청이 생긴다. */
    @Test
    void letsAnApplicantApplyAgainOnTheSameGenerationAfterCancelling() {
        CreatedInvite created = approvalTeam();
        UUID first = joinWith(friend, created.token()).requestId();
        world.cancel.cancel(friend, first);

        JoinedTeam again = joinWith(friend, created.token());

        assertThat(again.outcome()).isEqualTo(JoinOutcome.REQUESTED);
        assertThat(again.requestId()).isNotEqualTo(first);
    }

    /** 거절은 막는다 — 같은 회차로 다시 신청하면 {@code TEAM_INVITE_DENIED}. */
    @Test
    void refusesAReapplicationOnTheSameGenerationAfterADecline() {
        CreatedInvite created = approvalTeam();
        UUID requestId = joinWith(friend, created.token()).requestId();
        world.decline.decline(owner, created.teamId(), requestId);

        assertThatThrownBy(() -> joinWith(friend, created.token())).isInstanceOf(TeamInviteDeniedException.class);
        assertThat(world.resolve
                        .resolve(friend, InviteKey.token(created.token()))
                        .blockedReason())
                .isEqualTo(JoinBlockedReason.DENIED);
    }

    private CreatedInvite autoTeam() {
        return created(JoinPolicy.AUTO);
    }

    private CreatedInvite approvalTeam() {
        return created(JoinPolicy.APPROVAL);
    }

    private CreatedInvite created(JoinPolicy policy) {
        IssuedTeamInvite issued = world.team(owner, policy).invite();
        return new CreatedInvite(issued.invite().teamId(), issued.invite(), issued.token(), issued.code());
    }

    private JoinedTeam joinWith(UUID userId, String token) {
        return world.join.join(userId, InviteKey.token(token));
    }

    private void moveTo(Instant target) {
        world.clock.advance(Duration.between(world.clock.instant(), target));
    }

    private record CreatedInvite(UUID teamId, TeamInvite invite, String token, String code) {}
}
