package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.InMemoryTeams;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.join.CancelJoinRequest;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.view.ListTeamsBlockingWithdrawal;
import com.jaeychoi.omnime.domain.user.account.WithdrawalBlock;

/** 모임을 탈퇴의 두 창구로 옮겨 담는 자리 — 막는 모임은 {@link WithdrawalBlock}으로, 기다리던 가입 신청은 취소로. */
class TeamWithdrawalAdaptersTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-04T03:00:00Z"), ZoneOffset.UTC);

    private final InMemoryTeams teams = new InMemoryTeams();
    private final CreateTeam create =
            new CreateTeam(teams, userId -> new TeamAllowance(5, 10), TeamFixtures.DIGEST, CLOCK);
    private final JoinTeam join = new JoinTeam(
            teams,
            userId -> new TeamAllowance(5, 10),
            TeamFixtures.DIGEST,
            new InMemoryInviteCodeAttempts(10),
            TeamEvents.NONE,
            CLOCK);
    private final UUID owner = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();

    @Test
    void carriesTheTeamsThatBlockWithdrawalWithoutTeamTypes() {
        UUID team = create.create(owner, TeamFixtures.draft("주말 등산", JoinPolicy.AUTO))
                .team()
                .id();
        join(friend, team);

        assertThat(new TeamWithdrawalBlocker(new ListTeamsBlockingWithdrawal(teams)).blocksOf(friend))
                .containsExactly(new WithdrawalBlock(team, "주말 등산", "MEMBER", "ACTIVE", 2));
    }

    @Test
    void cancelsTheWaitingRequestsOfTheWithdrawnUser() {
        UUID team = create.create(owner, TeamFixtures.draft(JoinPolicy.APPROVAL))
                .team()
                .id();
        join(friend, team);

        new TeamWithdrawalTeardown(new CancelJoinRequest(teams, CLOCK)).tearDown(friend);
        new TeamWithdrawalTeardown(new CancelJoinRequest(teams, CLOCK)).tearDown(friend);

        assertThat(teams.requests(team)).extracting(r -> r.status()).containsExactly(JoinRequestStatus.CANCELED);
    }

    private void join(UUID userId, UUID teamId) {
        String token =
                teams.read(teamId).orElseThrow().revealInvite().orElseThrow().token();
        join.join(userId, InviteKey.token(token));
    }
}
