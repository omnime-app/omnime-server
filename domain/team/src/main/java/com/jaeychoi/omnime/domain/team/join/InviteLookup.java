package com.jaeychoi.omnime.domain.team.join;

import java.util.Optional;

import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.invite.InviteCode;
import com.jaeychoi.omnime.domain.team.invite.InviteCodeDigest;
import com.jaeychoi.omnime.domain.team.invite.InviteToken;
import com.jaeychoi.omnime.domain.team.invite.TeamInvite;
import com.jaeychoi.omnime.domain.team.invite.TeamInviteNotFoundException;

/** 토큰·코드로 초대를 찾는다. 미리보기와 들어가기가 같은 길로 찾는다. */
record InviteLookup(Teams teams, InviteCodeDigest digest) {

    /** @throws TeamInviteNotFoundException 그런 토큰·코드가 없다(404) */
    TeamInvite find(InviteKey key) {
        Optional<TeamInvite> found =
                switch (key) {
                    case InviteKey.Token token -> token.value() == null
                                    || token.value().isBlank()
                            ? Optional.empty()
                            : teams.findInviteByTokenHash(new InviteToken(token.value()).hash());
                    case InviteKey.Code code -> InviteCode.parse(code.value())
                            .flatMap(parsed -> teams.findInviteByCodeDigest(digest.of(parsed)));
                };
        return found.orElseThrow(TeamInviteNotFoundException::new);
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
