package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterTeams;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewedSchedule;

import lombok.RequiredArgsConstructor;

/**
 * 근무표가 만든 근무는 일정 쪽 쓰기(지우기·바꾸기·하위 작업·코스·분석 제안)로 다루지 않는다 — 카드도 만들지 않는다(2026-10-31 사용자). 근무는 근무표의
 * 길로만 바뀐다: 멤버는 근무 바꾸기 요청(카드), 모임장은 근무표 칸 바꾸기 카드({@code propose_roster_cells}). 모임장은 근무 바꾸기를 보낼 수 없어
 * ({@code ROSTER_SWAP_OWNER_EDITS}) 다음 길이 다르다 — 결과의 {@code user_can}이 자리에 맞춰 가리킨다.
 *
 * <p>앱의 길도 막혀 있다(근무는 보기만, 403 {@code SCHEDULE_READ_ONLY} — {@code ResolveScheduleAccess}·{@link Schedule#requireUserWritable}).
 * 이것은 그 앞에서 카드가 생기지 않게 하는 문이다 — 누를 수 없는 카드를 내밀지 않고, 자동 반영도 시도하지 않는다.
 *
 * <p><b>자기 알림만은 예외다</b>(2026-10-31 사용자) — 앱처럼 그 사람의 근무 알림은 Omni로도 바꾼다. 나에게만 닿고 되돌릴 수 있어 자동 반영 규칙도
 * 평소대로다.
 */
@RequiredArgsConstructor
public final class RosterShiftWrites {
    static final String ROSTER_SHIFT = "ROSTER_SHIFT";
    static final String MEMBER_CAN = "ask for a shift swap (근무 바꾸기) with ask_roster";
    static final String LEADER_CAN = "change the roster cell with a roster cell card (근무표 칸 바꾸기, ask_roster)";

    private final ViewSchedule viewSchedule;
    private final Rosters rosters;
    private final RosterTeams rosterTeams;

    /** 그 일정이 근무면 쓰지 않는다는 결과. 근무가 아니거나 보이지 않으면 비어 있다(보이지 않는 것은 원래 길이 가린다). */
    Optional<ToolOutput> refusedIfShift(ToolContext context, UUID scheduleId) {
        return refusedIfShift(context, scheduleId, false);
    }

    /**
     * 그 일정이 근무면 쓰지 않는다는 결과. 단 <b>자기 알림만 바꾸는 변경</b>은 지나간다 — 앱의 수정이 근무의 알림만은 받는 것과 같다(2026-10-31
     * 사용자, {@link ScheduleAccess#canChangeOwnTeamReminders}). 알림은 그 사람의 근무(멤버 줄)에만 적혀 남의 알림은 바꿀 수 없고, 다른 칸이
     * 하나라도 섞이면 지금처럼 막는다.
     *
     * @param ownReminders 그 사람의 알림만 바꾸는 변경인가
     */
    Optional<ToolOutput> refusedIfShift(ToolContext context, UUID scheduleId, boolean ownReminders) {
        UUID me = context.principal().userId();
        ViewedSchedule viewed;
        try {
            viewed = viewSchedule.view(me, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return Optional.empty();
        }
        Schedule schedule = viewed.schedule();
        if (!schedule.isRosterShift()) {
            return Optional.empty();
        }
        if (ownReminders && viewed.access().canChangeOwnTeamReminders()) {
            return Optional.empty();
        }
        boolean leader = rosters.find(schedule.rosterId())
                .map(Roster::teamId)
                .flatMap(rosterTeams::ownerOf)
                .filter(me::equals)
                .isPresent();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("not_proposed", ROSTER_SHIFT);
        notes.put("user_can", leader ? LEADER_CAN : MEMBER_CAN);
        return Optional.of(new ToolOutput(List.of(), notes));
    }
}
