package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.List;

/**
 * 일정 주인이 보는 답 현황(설계 G2).
 *
 * @param participants 함께하는 사람(주인 제외), 들어온 차례
 * @param pending 참여 요청에 아직 답하지 않은 사람, 요청한 차례
 * @param declined 못 간다고 한 사람, 답한 차례
 * @param noResponse 일정이 시작할 때까지 답하지 않아 닫힌 사람, 닫힌 차례
 */
public record TeamScheduleResponses(
        List<TeamResponder> participants,
        List<TeamResponder> pending,
        List<TeamResponder> declined,
        List<TeamResponder> noResponse) {

    public TeamScheduleResponses {
        noResponse = List.copyOf(noResponse);
        participants = List.copyOf(participants);
        pending = List.copyOf(pending);
        declined = List.copyOf(declined);
    }
}
