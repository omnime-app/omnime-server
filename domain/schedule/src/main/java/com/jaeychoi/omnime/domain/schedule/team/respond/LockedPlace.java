package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LockedSharing;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

/**
 * 일정 행을 잠근 뒤 다시 읽은 이 사람의 자리. 답하기·신청·받기는 잠근 다음 이것으로 판단한다 — 잠그기 전에 본 자리로 정하면 두
 * 기기가 동시에 누를 때 둘 다 같은 줄을 바꾼다(공유 링크 수락과 같은 방식).
 */
record LockedPlace(ScheduleTeam team, MyPlace place, List<TeamScheduleRequest> requests) {

    /** @throws ScheduleNotFoundException 모임 일정이 아니거나, 숨겼거나, 이 사람에게 보이지 않는다 */
    static LockedPlace of(LockedSharing locked, UUID userId, TeamScheduleRecords records, TeamDirectory teams) {
        UUID scheduleId = locked.scheduleId();
        ScheduleTeam team = records.teamOf(scheduleId)
                .filter(found -> !found.isHidden())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (teams.statusOf(team.teamId())
                .filter(status -> status != TeamLifecycle.PENDING_DELETE)
                .isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        boolean owner = locked.ownerId().equals(userId);
        boolean member = !owner && locked.memberRoleOf(userId).isPresent();
        List<TeamScheduleRequest> requests = records.requestsOf(scheduleId, userId);
        MyPlace place = MyPlace.decide(
                        owner,
                        member,
                        owner || member ? Optional.empty() : teams.roleOf(team.teamId(), userId),
                        team.acceptsApplications(),
                        requests,
                        team.categoryType().includesWholeTeam())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        return new LockedPlace(team, place, requests);
    }

    Optional<TeamScheduleRequest> request(TeamRequestKind kind) {
        return requests.stream().filter(request -> request.kind() == kind).findFirst();
    }
}
