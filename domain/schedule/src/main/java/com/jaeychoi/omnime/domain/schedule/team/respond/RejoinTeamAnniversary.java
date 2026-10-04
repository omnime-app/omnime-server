package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 스스로 뺀 팀원 모두의 일정(기념일)을 내 캘린더에 다시 넣는다({@code POST /v1/schedules/{id}/team/rejoin}). 편집 자리의 멤버가
 * 되고 "뺐다" 표식(취소된 참여 요청 줄)은 받아들임으로 닫는다. 이미 참여자면 그대로 성공이다.
 */
@RequiredArgsConstructor
public class RejoinTeamAnniversary {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final Clock clock;

    /**
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 끝난 모임의 일정이다(403)
     * @throws TeamScheduleRejoinNotAllowedException 기념일이 아니거나 뺀 자리가 아니다(409)
     */
    public MyPlace rejoin(UUID userId, UUID scheduleId) {
        access.of(userId, scheduleId).requireWritable();
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    if (!current.team().categoryType().includesWholeTeam()) {
                        throw new TeamScheduleRejoinNotAllowedException(scheduleId, current.place());
                    }
                    if (current.place() == MyPlace.PARTICIPANT || current.place() == MyPlace.CREATOR) {
                        return current.place();
                    }
                    if (current.place() != MyPlace.REMOVED) {
                        throw new TeamScheduleRejoinNotAllowedException(scheduleId, current.place());
                    }
                    locked.addMember(userId, ScheduleRole.EDITOR, null, HiddenFields.none(), now);
                    current.request(TeamRequestKind.INVITE)
                            .filter(marker -> marker.status() == TeamRequestStatus.CANCELED)
                            .ifPresent(marker -> records.save(
                                    marker.reopened(now).decided(TeamRequestStatus.ACCEPTED, userId, now)));
                    return MyPlace.PARTICIPANT;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
