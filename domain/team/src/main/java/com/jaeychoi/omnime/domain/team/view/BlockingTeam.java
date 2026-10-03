package com.jaeychoi.omnime.domain.team.view;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamRole;

/**
 * 탈퇴를 막는 모임 하나 — 그 사람이 팀장·팀원으로 있는 진행·끝난 모임.
 *
 * @param memberCount 팀장을 포함한 팀원 수. 화면이 "팀장을 넘기거나 모임을 삭제해 주세요"와 "나가 주세요"를 가른다
 */
public record BlockingTeam(Team team, TeamRole role, int memberCount) {}
