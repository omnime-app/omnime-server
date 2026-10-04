package com.jaeychoi.omnime.domain.team.view;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamRole;

/**
 * 탈퇴를 막는 모임 하나 — 그 사람이 모임장·멤버으로 있는 진행·끝난 모임.
 *
 * @param memberCount 모임장을 포함한 멤버 수. 화면이 "모임장을 넘기거나 모임을 삭제해 주세요"와 "나가 주세요"를 가른다
 */
public record BlockingTeam(Team team, TeamRole role, int memberCount) {}
