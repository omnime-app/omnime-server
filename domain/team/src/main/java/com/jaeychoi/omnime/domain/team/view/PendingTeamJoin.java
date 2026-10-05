package com.jaeychoi.omnime.domain.team.view;

import com.jaeychoi.omnime.domain.team.TeamOverview;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;

/** 내가 남긴 기다리는 가입 신청과 그 모임 — 초대 미리보기와 같은 모임 정보(모임장·멤버 수)를 함께 싣는다. */
public record PendingTeamJoin(TeamJoinRequest request, TeamOverview team) {}
