package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.Reconfirm;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 다시 묻기에 답한다({@code PUT /v1/schedules/{id}/team/reconfirm}, 설계 5·7절). {@code occurrenceDate}가 비면 계열 전체의 다시
 * 묻기, 있으면 그 회차의 것이다.
 *
 * <ul>
 *   <li>참여할게요 — 그 다시 묻기를 받아들임으로 닫는다. 멤버는 그대로다.
 *   <li>계열에 못 가요 — 다시 묻기를 거절로 닫고 일정에서 빠진다(주인에게 "참여를 거절했어요"). 빠지기와 같은 길이라({@link DeleteOrLeaveSchedule#leave}) 남은 요청·
 *       신청·기다리는 회차 다시 묻기는 취소로 닫히고, 신청 받는 일정이면 다시 신청할 수 있다.
 *   <li>회차에 못 가요 — 다시 묻기를 거절로 닫고 그 회차에서만 빠진다(회차별 빠짐). 그 회차는 이 사람에게만 취소로 보이고 함께하는 챌린지의
 *       그 회차 분모에서 빠진다 — 그래서 남은 사람이 모두 해냈으면 그 회차를 완료로 적는다.
 * </ul>
 *
 * <p>일정 행을 잠근 뒤 기다리는 줄을 다시 읽고 정한다. 일정 주인에게는 다시 묻기가 없다.
 */
@RequiredArgsConstructor
public class AnswerTeamReconfirm {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final DeleteOrLeaveSchedule leaving;
    private final AfterSomeoneLeft afterSkipping;
    private final Clock clock;

    /**
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 끝난 모임의 일정이다(403)
     * @throws TeamScheduleReconfirmNotPendingException 기다리는 그 다시 묻기가 없다(409)
     */
    public ReconfirmAnswered answer(UUID userId, UUID scheduleId, LocalDate occurrenceDate, TeamScheduleAnswer answer) {
        access.of(userId, scheduleId).requireWritable();
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    TeamScheduleRequest pending = current.requests().stream()
                            .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                            .filter(request -> Objects.equals(request.occurrenceDate(), occurrenceDate))
                            .findFirst()
                            .orElseThrow(
                                    () -> new TeamScheduleReconfirmNotPendingException(scheduleId, occurrenceDate));
                    if (answer == TeamScheduleAnswer.JOIN) {
                        records.save(pending.decided(TeamRequestStatus.ACCEPTED, userId, now));
                        return answered(scheduleId, userId, Optional.of(current.place()));
                    }
                    TeamScheduleRequest declined = pending.decided(TeamRequestStatus.DECLINED, userId, now);
                    records.save(declined);
                    if (pending.coversSeries()) {
                        leaving.leaveDeclining(userId, scheduleId, declined);
                        return answered(scheduleId, userId, placeAfterLeaving(current, userId));
                    }
                    records.skip(scheduleId, userId, occurrenceDate);
                    afterSkipping.settle(locked.ownerId(), scheduleId);
                    return answered(scheduleId, userId, Optional.of(current.place()));
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    private ReconfirmAnswered answered(UUID scheduleId, UUID userId, Optional<MyPlace> place) {
        return new ReconfirmAnswered(place, Reconfirm.of(records.requestsOf(scheduleId, userId)));
    }

    /** 빠진 뒤의 자리 — 멤버가 아니니 요청·신청과 모임 역할로 정한다. 보이지 않게 됐으면 비어 있다. */
    private Optional<MyPlace> placeAfterLeaving(LockedPlace before, UUID userId) {
        return MyPlace.decide(
                false,
                false,
                teams.roleOf(before.team().teamId(), userId),
                before.team().acceptsApplications(),
                records.requestsOf(before.team().scheduleId(), userId),
                before.team().categoryType().includesWholeTeam());
    }
}
