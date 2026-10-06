package com.jaeychoi.omnime.domain.team.invite;

/** 초대와 그 토큰·코드 원문. 모임장에게만 돌려준다. */
public record IssuedTeamInvite(TeamInvite invite, String token, String code) {

    @Override
    public String toString() {
        return "IssuedTeamInvite[invite=" + invite + "]";
    }
}
