package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 관심 없음과 다시 보기({@code PUT|DELETE /v1/schedules/{id}/team/dismissal}). 신청할 수 있는 일정을 이 사람의 "참여할 수 있는
 * 일정" 칸에서 빼 "관심 없는 일정"으로 모은다. 자리는 그대로 {@link MyPlace#CAN_APPLY}다 — 관심 없는 일정에서도 신청할 수 있다.
 *
 * <p>내 줄만 쓰고 일정은 바꾸지 않는다. 그래서 끝난 모임의 일정에도 둘 수 있고, 만든 사람에게 알리지 않고 배지도 바뀌지 않는다. 참여를
 * 신청하면 풀리고({@link ApplyToTeamSchedule}), 모임을 떠나면 지워지며, 일정 시간이 바뀌어도 그대로다.
 */
@RequiredArgsConstructor
public class DismissTeamSchedule {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final Clock clock;

    /**
     * 관심 없음으로 둔다. 이미 두었으면 그대로 성공이다. 자리는 일정 행을 잠근 뒤 다시 읽어 정한다 — 신청과 엇갈리면 한쪽이 기다린다.
     *
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws TeamScheduleDismissNotAllowedException 신청 가능 자리가 아니다(409)
     */
    public void dismiss(UUID userId, UUID scheduleId) {
        access.of(userId, scheduleId);
        links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    if (current.place() != MyPlace.CAN_APPLY) {
                        throw new TeamScheduleDismissNotAllowedException(scheduleId, "place is " + current.place());
                    }
                    records.dismiss(scheduleId, userId, clock.instant());
                    return true;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /** 관심 없음을 푼다(다시 보기·되돌리기). 두지 않았거나 이미 풀렸어도 성공이다 — 내 줄 하나만 지우므로 잠그지 않는다. */
    public void undismiss(UUID userId, UUID scheduleId) {
        records.undismiss(scheduleId, userId);
    }
}
