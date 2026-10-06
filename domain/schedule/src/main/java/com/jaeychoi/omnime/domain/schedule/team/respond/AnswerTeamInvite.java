package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 참여 요청에 답한다({@code PUT /v1/schedules/{id}/team/answer}). 참여할게요면 편집 자리의 멤버가 되어 캘린더에 들어가고, 못 가요면
 * 요청이 거절로 닫힌다. 못 간다고 했거나 답 없이 닫힌 요청에도 참여할게요를 고를 수 있다("참여로 바꾸기"). 못 가요와 참여로 바꾸기는
 * 일정 주인에게 알린다.
 *
 * <p>같은 답을 두 번 보내면 두 번째도 성공이다(이미 원하는 상태다). 일정 행을 잠근 뒤 자리를 다시 읽고 정한다.
 */
@RequiredArgsConstructor
public class AnswerTeamInvite {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final TeamScheduleEvents events;
    private final Clock clock;

    /**
     * @return 답한 뒤의 자리
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 끝난 모임의 일정이다(403)
     * @throws TeamScheduleAnswerNotAllowedException 참여 요청을 받은 자리가 아니다(409)
     */
    public MyPlace answer(UUID userId, UUID scheduleId, TeamScheduleAnswer answer) {
        access.of(userId, scheduleId).requireWritable();
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    Optional<TeamScheduleRequest> invite = current.request(TeamRequestKind.INVITE);
                    if (answer == TeamScheduleAnswer.JOIN) {
                        if (current.place() == MyPlace.PARTICIPANT
                                && invite.map(found -> found.status() == TeamRequestStatus.ACCEPTED)
                                        .orElse(false)) {
                            return MyPlace.PARTICIPANT;
                        }
                        requireInvited(scheduleId, current, answer, MyPlace.INVITED, MyPlace.DECLINED);
                        locked.addMember(userId, ScheduleRole.EDITOR, null, HiddenFields.none(), now);
                        TeamScheduleRequest accepted =
                                invite.orElseThrow().decided(TeamRequestStatus.ACCEPTED, userId, now);
                        records.save(accepted);
                        if (current.place() == MyPlace.DECLINED) {
                            events.rejoined(current.team(), accepted);
                        }
                        return MyPlace.PARTICIPANT;
                    }
                    if (current.place() == MyPlace.DECLINED) {
                        return MyPlace.DECLINED;
                    }
                    requireInvited(scheduleId, current, answer, MyPlace.INVITED);
                    TeamScheduleRequest declined =
                            invite.orElseThrow().decided(TeamRequestStatus.DECLINED, userId, now);
                    records.save(declined);
                    events.declined(current.team(), declined);
                    return MyPlace.DECLINED;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    private static void requireInvited(
            UUID scheduleId, LockedPlace current, TeamScheduleAnswer answer, MyPlace... allowed) {
        for (MyPlace place : allowed) {
            if (current.place() == place) {
                return;
            }
        }
        throw new TeamScheduleAnswerNotAllowedException(scheduleId, current.place(), answer);
    }
}
