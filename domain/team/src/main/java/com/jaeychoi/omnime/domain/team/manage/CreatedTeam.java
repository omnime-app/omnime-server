package com.jaeychoi.omnime.domain.team.manage;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.invite.IssuedTeamInvite;

/** 만든 모임과 함께 만든 첫 초대. */
public record CreatedTeam(Team team, IssuedTeamInvite invite) {}
