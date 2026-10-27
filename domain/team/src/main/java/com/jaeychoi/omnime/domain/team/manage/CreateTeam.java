package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.InviteSecrets;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 모임을 만든다. 만든 사람이 모임장이 되고 초대 하나를 바로 만든다. 내 모임 수는 만든 사람을 잠근 뒤에 센다 — 두 기기에서 동시에
 * 만들거나 만들면서 다른 모임에 들어가도 한도를 넘지 않는다.
 */
@RequiredArgsConstructor
public class CreateTeam {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final InviteCodeDigest digest;
    private final Clock clock;

    /**
     * 만들기 전에 한도만 본다 — AI가 카드를 내밀기 전에 같은 셈(내 모임 수)으로 묻는다. 만들 때 잠근 뒤 다시 센다.
     *
     * @throws PlanLimitExceededException 내 모임 수가 한도다({@code TEAM_LIMIT})
     */
    public void requireRoom(UUID userId) {
        allowances.of(userId).requireRoomForAnotherTeam(teams.teamCountOf(userId));
    }

    /**
     * @throws InvalidTeamException 끝나는 날이 지났다(400)
     * @throws PlanLimitExceededException 내 모임 수가 한도다(402 {@code TEAM_LIMIT})
     */
    public CreatedTeam create(UUID userId, TeamDraft draft) {
        Instant now = clock.instant();
        draft.requireEndsAfter(now);
        return teams.lockedUser(userId, user -> {
            allowances.of(userId).requireRoomForAnotherTeam(user.teamCount());
            Team team = Team.create(draft, now);
            TeamInvite invite = TeamInvite.first(team.id(), userId, now);
            InviteSecrets secrets = InviteSecrets.issue(digest, user::inviteCodeTaken);
            user.insertTeam(team, TeamMember.owner(team.id(), userId, now), invite, secrets);
            return new CreatedTeam(
                    team,
                    new IssuedTeamInvite(
                            invite, secrets.token().value(), secrets.code().value()));
        });
    }
}
