package com.jaeychoi.omnime.domain.team.manage;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamLeaveReason;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamNotFoundException;
import com.jaeychoi.omnime.domain.team.TeamOwnerOnlyException;
import com.jaeychoi.omnime.domain.team.TeamRole;
import com.jaeychoi.omnime.domain.team.Teams;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 모임장이 삭제 대기 중인 모임을 7일 안에 직전 상태(진행 또는 끝남)로 되살린다.
 *
 * <p>삭제 대기 동안 다른 모임에 들어가 지금 모임 수가 한도인 멤버은 돌아오지 않는다 — 나가기처럼 정리되고(일정은 가장 먼저 참여한
 * 사람에게) 못 들어오는 사람으로 적지 않는다. 모임장 본인이 한도면 뺄 수 없으니 되살리기를 막는다.
 *
 * <p>잠금은 사용자 → 모임 차례를 지키려고 멤버 목록을 먼저 읽고 모임장과 멤버 모두를 id 차례로 잠근 뒤 모임을 잠근다. 삭제 대기
 * 중인 모임에는 아무도 들어올 수 없으므로 잠근 뒤의 멤버은 먼저 읽은 목록 안에 있다.
 */
@RequiredArgsConstructor
public class RestoreTeam {

    private final Teams teams;
    private final TeamAllowances allowances;
    private final TeamSchedules schedules;
    private final TeamEvents events;
    private final TeamIntegrations integrations;
    private final Clock clock;

    /**
     * @throws TeamNotFoundException 보이지 않는 모임이다(404)
     * @throws TeamOwnerOnlyException 모임장이 아니다(403)
     * @throws TeamNotRestorableException 삭제 대기가 아니거나 7일이 지났다(409)
     * @throws PlanLimitExceededException 모임장의 모임 수가 한도다(402 {@code TEAM_LIMIT})
     */
    public RestoredTeam restore(UUID userId, UUID teamId) {
        Instant now = clock.instant();
        List<UUID> people = teams.read(teamId).orElseThrow(() -> new TeamNotFoundException(teamId)).members().stream()
                .map(TeamMember::userId)
                .toList();
        return teams.locked(teamId, people, locked -> {
                    locked.requireOwner(userId);
                    Team team = locked.team();
                    if (!team.restorableAt(now)) {
                        throw new TeamNotRestorableException(teamId);
                    }
                    allowances.of(userId).requireRoomForAnotherTeam(locked.teamCountOf(userId));
                    List<UUID> excluded = new ArrayList<>();
                    for (TeamMember member : locked.members()) {
                        if (member.role() == TeamRole.OWNER || !people.contains(member.userId())) {
                            continue;
                        }
                        int limit = allowances.of(member.userId()).maxTeams();
                        if (locked.teamCountOf(member.userId()) >= limit) {
                            schedules.detach(teamId, member.userId(), ScheduleManagers.automatic());
                            locked.removeMember(member.userId(), TeamLeaveReason.RESTORE_LIMIT, now);
                            excluded.add(member.userId());
                        }
                    }
                    Team restored = team.restored(now);
                    locked.save(restored);
                    integrations.restored(teamId);
                    events.restored(
                            restored,
                            userId,
                            locked.members().stream()
                                    .map(TeamMember::userId)
                                    .filter(member -> !excluded.contains(member))
                                    .toList());
                    if (!excluded.isEmpty()) {
                        events.restoreExcluded(restored, excluded);
                    }
                    return new RestoredTeam(restored, excluded);
                })
                .orElseThrow(() -> new TeamNotFoundException(teamId));
    }
}
