package com.jaeychoi.omnime.domain.team.invite;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/**
 * 새 초대를 만든다 — 같은 행에서 토큰·코드를 새로 뽑고 회차를 올리고 기간을 다시 7일로. 이전 링크·QR·코드는 그 순간 쓸 수 없다.
 * 꺼져 있던 초대도 이것으로 다시 켠다. 예전 회차에 못 들어오게 된 사람도 새 회차로는 들어올 수 있다.
 */
@RequiredArgsConstructor
public class RenewTeamInvite {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final InviteCodeDigest digest;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 진행 중인 모임이 아니다(410)
     */
    public OwnedTeamInvite renew(UUID userId, UUID teamId) {
        Instant now = clock.instant();
        return teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    locked.requireActive();
                    TeamInvite renewed = locked.invite()
                            .map(invite -> invite.renewed(userId, now))
                            .orElseGet(() -> TeamInvite.first(teamId, userId, now));
                    locked.writeInvite(renewed, InviteSecrets.issue(digest, locked::inviteCodeTaken));
                    return OwnedTeamInvite.of(locked, allowances, now);
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
