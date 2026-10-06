package com.jaeychoi.omnime.domain.team.manage;

import java.util.UUID;

import com.jaeychoi.omnime.domain.team.TeamEndedException;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.TeamState;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

import lombok.RequiredArgsConstructor;

/**
 * 나가기 전 미리 보기({@code GET /v1/teams/{id}/leave-preview}) — 나가기({@link LeaveTeam})와 같은 갈래로 가르되 바꾸지 않는다.
 * 잠그지 않고 읽는다: 보여 준 뒤 바뀐 것은 나가기의 409가 막는다.
 */
@RequiredArgsConstructor
public class PreviewLeaveTeam {

    private final Teams teams;
    private final TeamSchedules schedules;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws OwnerCannotLeaveTeamException 멤버이 남은 모임장이다(409)
     * @throws TeamEndedException 이미 삭제 대기인 모임의 모임장이다(410)
     */
    public LeavePreview preview(UUID userId, UUID teamId) {
        TeamState state = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId));
        if (state.requireVisibleTo(userId) == TeamRole.OWNER) {
            state.requireNotPendingDelete();
            if (state.memberCount() > 1) {
                throw new OwnerCannotLeaveTeamException(teamId);
            }
            return new LeavePreview(true, LeaveOutlook.none());
        }
        return new LeavePreview(false, schedules.leaveOutlookOf(teamId, userId));
    }
}
