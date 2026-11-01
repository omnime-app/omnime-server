package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamLeaveReason;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 모임에서 나간다. 세 갈래다.
 *
 * <ul>
 *   <li><b>멤버</b> — 내가 만든 앞으로 일정마다 관리자를 골라야 한다. 빠졌거나 후보가 아닌 사람을 골랐으면 그 일정과 후보를 실어
 *       막는다. 고른 대로 일정을 넘기고 멤버 줄을 지운다.
 *   <li><b>멤버이 남은 모임장</b> — 나갈 수 없다. 모임장을 넘기거나 모임을 삭제한다.
 *   <li><b>혼자 남은 모임장</b> — 모임 삭제와 같다. 다만 앞으로 일정을 보지 않는다(혼자인 모임의 일정은 함께할 사람이 없다).
 *       닫힌 가입 신청의 신청자에게만 알린다 — 삭제를 알릴 멤버이 없다.
 * </ul>
 */
@RequiredArgsConstructor
public class LeaveTeam {

    private final Teams teams;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final Clock clock;

    /**
     * @param managers 일정 id → 고른 관리자. 고를 일정이 없으면 비어 있어도 된다
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamManagerRequiredException 관리자를 골라야 하는 일정이 있다(409)
     * @throws OwnerCannotLeaveTeamException 멤버이 남은 모임장이다(409)
     * @throws TeamEndedException 이미 삭제 대기인 모임의 모임장이다(410)
     */
    public LeftTeam leave(UUID userId, UUID teamId, Map<UUID, UUID> managers) {
        Instant now = clock.instant();
        return teams.locked(teamId, List.of(), locked -> {
                    TeamRole role = locked.requireVisibleTo(userId);
                    if (role == TeamRole.OWNER) {
                        locked.requireNotPendingDelete();
                        if (locked.memberCount() > 1) {
                            throw new OwnerCannotLeaveTeamException(teamId);
                        }
                        List<TeamJoinRequest> declined = locked.pendingRequests();
                        Team deleted = locked.team().markedForDeletion(now);
                        locked.save(deleted);
                        locked.declinePendingRequests(userId, now);
                        schedules.hide(teamId);
                        declined.forEach(request -> events.joinDeclined(deleted, request));
                        return new LeftTeam(deleted, true, Map.of());
                    }
                    List<ScheduleHandover> needed = schedules.handoverNeededBy(teamId, userId);
                    List<ScheduleHandover> missing = needed.stream()
                            .filter(handover -> !handover.accepts(managers.get(handover.scheduleId())))
                            .toList();
                    if (!missing.isEmpty()) {
                        throw new TeamManagerRequiredException(teamId, missing);
                    }
                    Map<UUID, UUID> chosen = new HashMap<>();
                    needed.forEach(handover -> chosen.put(handover.scheduleId(), managers.get(handover.scheduleId())));
                    schedules.detach(teamId, userId, ScheduleManagers.chosen(chosen));
                    locked.removeMember(userId, TeamLeaveReason.LEFT, now);
                    return new LeftTeam(locked.team(), false, chosen);
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
