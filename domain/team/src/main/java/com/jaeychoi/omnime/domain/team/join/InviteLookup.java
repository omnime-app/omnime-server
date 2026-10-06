package com.jaeychoi.omnime.domain.team.join;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteCode;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.InviteToken;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteCodeAttemptsException;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;

/**
 * 토큰·코드로 초대를 찾는다. 미리보기와 들어가기가 같은 길로 찾는다.
 *
 * <p>코드로 찾을 때만 틀린 시도를 센다 — 찾기 전에 횟수를 다 썼는지 보고, 못 찾으면 하나 센다. 코드 모양이 아닌 것도 틀린
 * 시도다(없는 코드와 같다).
 */
record InviteLookup(Teams teams, InviteCodeDigest digest, InviteCodeAttempts attempts) {

    /**
     * @throws TeamInviteNotFoundException 그런 토큰·코드가 없다(404)
     * @throws TeamInviteCodeAttemptsException 코드를 너무 많이 틀렸다(429)
     */
    TeamInvite find(UUID userId, InviteKey key) {
        return switch (key) {
            case InviteKey.Token token -> (token.value() == null
                                    || token.value().isBlank()
                            ? Optional.<TeamInvite>empty()
                            : teams.findInviteByTokenHash(new InviteToken(token.value()).hash()))
                    .orElseThrow(TeamInviteNotFoundException::new);
            case InviteKey.Code code -> findByCode(userId, code);
        };
    }

    private TeamInvite findByCode(UUID userId, InviteKey.Code code) {
        if (attempts.exhausted(userId)) {
            throw new TeamInviteCodeAttemptsException(userId);
        }
        Optional<TeamInvite> found =
                InviteCode.parse(code.value()).flatMap(parsed -> teams.findInviteByCodeDigest(digest.of(parsed)));
        if (found.isEmpty()) {
            attempts.recordFailure(userId);
            throw new TeamInviteNotFoundException();
        }
        return found.get();
    }

    /**
     * 찾은 뒤 모임을 다시 읽었을 때의 초대. 그 사이 새 초대로 바뀌었으면 찾은 토큰·코드는 더는 없는 것이다.
     *
     * @throws TeamInviteNotFoundException 회차가 바뀌었다(404)
     */
    TeamInvite current(TeamState state, TeamInvite found) {
        return state.invite()
                .filter(invite -> invite.generation() == found.generation())
                .orElseThrow(TeamInviteNotFoundException::new);
    }
}
