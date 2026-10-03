package com.jaeychoi.omnime.domain.team.view;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/** 내가 남긴 기다리는 가입 신청과 그 모임. */
public record PendingTeamJoin(TeamJoinRequest request, Team team) {}
