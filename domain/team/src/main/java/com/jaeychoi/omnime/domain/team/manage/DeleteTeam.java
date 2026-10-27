package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 모임을 삭제한다 — 바로 지우지 않고 삭제 대기로 보내 7일 동안 되살릴 수 있게 한다. 앞으로 일정이 있으면 막는다. 기다리던
 * 가입 신청은 거절로 닫고, 모임 일정은 캘린더에서 뺀다. 멤버 줄은 남긴다(되살리기 위해). 멤버과 닫힌 신청의 신청자에게
 * 알린다.
 */
@RequiredArgsConstructor
public class DeleteTeam {

    private final Teams teams;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final Clock clock;

    /** 앞으로 일정이 있어 지울 수 없는가 — AI가 카드를 내밀기 전에 같은 규칙으로 묻는다. 지울 때 잠근 뒤 다시 본다. */
    public boolean blockedByUpcomingSchedules(UUID teamId) {
        return !schedules.upcomingOf(teamId).isEmpty();
    }

    /**
     * @return 삭제 대기가 된 모임({@link Team#purgeAt()}에 완전 삭제)
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamEndedException 이미 삭제 대기다(410)
     * @throws TeamHasUpcomingSchedulesException 앞으로 일정이 있다(409)
     */
    public Team delete(UUID userId, UUID teamId) {
        Instant now = clock.instant();
        return teams.locked(teamId, List.of(), locked -> {
                    locked.requireOwner(userId);
                    locked.requireNotPendingDelete();
                    List<UpcomingTeamSchedule> upcoming = schedules.upcomingOf(teamId);
                    if (!upcoming.isEmpty()) {
                        throw new TeamHasUpcomingSchedulesException(teamId, upcoming);
                    }
                    List<TeamJoinRequest> declined = locked.pendingRequests();
                    Team deleted = locked.team().markedForDeletion(now);
                    locked.save(deleted);
                    locked.declinePendingRequests(userId, now);
                    schedules.hide(teamId);
                    declined.forEach(request -> events.joinDeclined(deleted, request));
                    events.deleted(
                            deleted,
                            userId,
                            locked.members().stream().map(TeamMember::userId).toList());
                    return deleted;
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
