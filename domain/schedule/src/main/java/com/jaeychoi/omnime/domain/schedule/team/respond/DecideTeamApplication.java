package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleTeam;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 일정 주인이 참여 신청을 받거나 거절한다({@code POST /v1/schedules/{id}/team/applications/{userId}/accept|decline}). 받으면 신청자가
 * 편집 자리의 멤버가 되어 캘린더에 들어가고, 거절하면 그 사람은 다시 신청하지 못한다. 같은 결정을 두 번 보내면 두 번째도 성공이다(알림은
 * 처음 한 번만). 신청한 사람에게 결정을 알린다.
 */
@RequiredArgsConstructor
public class DecideTeamApplication {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final TeamScheduleEvents events;
    private final Clock clock;

    /**
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 주인이 아니다 · 끝난 모임이다(403)
     * @throws TeamApplicationNotFoundException 그 사람의 기다리는 신청이 없다(404)
     */
    public void accept(UUID userId, UUID scheduleId, UUID applicantId) {
        decide(userId, scheduleId, applicantId, TeamRequestStatus.ACCEPTED);
    }

    /** @see #accept */
    public void decline(UUID userId, UUID scheduleId, UUID applicantId) {
        decide(userId, scheduleId, applicantId, TeamRequestStatus.DECLINED);
    }

    private void decide(UUID userId, UUID scheduleId, UUID applicantId, TeamRequestStatus decision) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        if (granted.teamPlace().isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        Instant now = clock.instant();
        links.locked(scheduleId, locked -> {
                    ScheduleTeam team =
                            records.teamOf(scheduleId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
                    TeamScheduleRequest application = records.requestsOf(scheduleId, applicantId).stream()
                            .filter(request -> request.kind() == TeamRequestKind.APPLY)
                            .findFirst()
                            .orElseThrow(() -> new TeamApplicationNotFoundException(scheduleId, applicantId));
                    if (application.status() == decision) {
                        return decision;
                    }
                    if (application.status() != TeamRequestStatus.PENDING
                            || teams.roleOf(team.teamId(), applicantId).isEmpty()) {
                        throw new TeamApplicationNotFoundException(scheduleId, applicantId);
                    }
                    if (decision == TeamRequestStatus.ACCEPTED) {
                        locked.addMember(applicantId, ScheduleRole.EDITOR, null, HiddenFields.none(), now);
                    }
                    TeamScheduleRequest decided = application.decided(decision, userId, now);
                    records.save(decided);
                    events.applicationDecided(team, decided);
                    return decision;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
