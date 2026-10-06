package com.jaeychoi.omnime.domain.team.view;

import java.util.List;

/**
 * 내 모임 화면.
 *
 * @param teams 내가 모임장·멤버인 모임. 삭제 대기 중인 모임은 내가 모임장일 때만 있다
 * @param requests 내가 남긴 기다리는 가입 신청
 * @param used 내 모임 수 — 진행·끝난 모임 + 진행 중인 모임에 남긴 신청. 삭제 대기는 세지 않는다
 * @param maxTeams 내 요금제가 허락하는 모임 수
 */
public record MyTeams(List<TeamDetail> teams, List<PendingTeamJoin> requests, int used, int maxTeams) {

    public MyTeams {
        teams = List.copyOf(teams);
        requests = List.copyOf(requests);
    }
}
