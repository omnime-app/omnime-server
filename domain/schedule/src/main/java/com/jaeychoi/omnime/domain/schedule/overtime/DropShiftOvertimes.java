package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/**
 * 근무표가 모임 근무를 지울 때 그 근무의 연장도 지우고 남긴 사람에게 알린다(연장 기획 10-31 정함 · #533 설계 메모 1~2).
 *
 * <ul>
 *   <li>근무표의 칸 열쇠는 (사람, 날, 근무)다. 그대로인 칸은 일정 id를 잇고 시각만 맞추므로 연장이 그대로 남는다("시각만 바뀌면 유지").
 *       사람·날·근무가 달라진 칸은 옛 일정을 지우고 새 일정을 만든다 — 다른 사람에게 넘어간 것도, 같은 사람·같은 날인데 근무 종류만 바뀐
 *       것(오픈 → 마감)도 "근무가 지워진 것"이라 여기로 온다.
 *   <li><b>지난날 근무의 연장은 남는다.</b> 근무 날이 오늘(근무표 시간대)보다 이전이면 지우지 않는다 — 게시·근무 바꾸기는 지난날을 바꾸지
 *       않고, 근무표 지우기는 지난 근무도 지움 표시하지만 그 기록은 남긴다(지움 표시라 아무에게도 실리지 않을 뿐).
 * </ul>
 *
 * 근무표를 잠근 트랜잭션 안에서 불린다 — 연장 줄 지우기는 근무 일정 지우기와 한 커밋이고, 알림은 커밋된 뒤에 간다({@link ShiftOvertimeEvents#dropped}).
 */
public class DropShiftOvertimes {

    private final ShiftOvertimes overtimes;
    private final ShiftOvertimeEvents events;
    private final Clock clock;

    public DropShiftOvertimes(ShiftOvertimes overtimes, ShiftOvertimeEvents events, Clock clock) {
        this.overtimes = overtimes;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @param shift 지우는 근무 일정(지우기 직전에 읽은 것)
     * @param teamId 그 근무의 모임
     * @return 지운 연장 줄 수
     */
    public int rosterRemoved(Schedule shift, UUID teamId) {
        LocalDate day = shift.startAt().atZoneSameInstant(shift.timezone()).toLocalDate();
        if (day.isBefore(LocalDate.ofInstant(clock.instant(), shift.timezone()))) {
            return 0;
        }
        List<RemovedShiftOvertime> removed = overtimes.removeAll(shift.id());
        removed.forEach(
                row -> events.dropped(new DroppedShiftOvertime(row.userId(), shift.id(), teamId, day, row.minutes())));
        return removed.size();
    }
}
