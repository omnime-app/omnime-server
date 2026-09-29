package com.jaeychoi.omnime.app.api.config;

import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrence;

/**
 * 변경 제안 하나({@code draft})가 확정 일정 하나({@code current})에 <b>무엇을 적는지</b> — 계열이면 {@link ScheduleUpdate}, 이번
 * 회차만이면 {@link ReviseOccurrence.Change}. <b>반영({@link ProposalScheduleMutator})과 미리 보기가 이 계산 하나를 쓴다</b> — 둘이 따로
 * 계산하면 카드가 보여 준 것과 들어가는 것이 어긋난다(2026-09-29). 시각 계산 자체는 {@link ScheduleDraft#timesAfter}다.
 *
 * <p>적는 값만 만든다. 누구의 일정으로 적는지·실제로 적는 일은 부르는 쪽의 몫이다.
 */
record ProposalScheduleChange(Schedule current, ScheduleDraft draft) {

    /**
     * 계열(그 일정)에 적을 수정. <b>바뀐 값만 얹는다</b> — 시각은 계산한 뒤의 값 그대로이고(같으면 같은 값), 제목·장소·종류는 말했을
     * 때만 온다. 설명은 넘기지 않는다.
     *
     * @throws AllDayTimeShiftException 종일 일정에 분 이동만 왔다
     * @throws InvalidScheduleTimeRangeException 끝이 시작보다 앞선다({@link ScheduleDraft.Times#endsBeforeStart})
     */
    ScheduleUpdate seriesUpdate() {
        if (draft.refusesMinuteShiftOn(current.allDay())) {
            throw new AllDayTimeShiftException(current.id());
        }
        // 날짜·시각은 일정 자신의 시간대에서 읽는다(ScheduleDraft#startMovedFrom).
        ScheduleDraft.Times after = draft.timesAfter(
                new ScheduleDraft.Times(current.startAt(), current.endAt(), current.allDay()), current.timezone());
        requireEndAfterStart(after);
        return new ScheduleUpdate(
                draft.newTitle(),
                null,
                after.startAt(),
                after.endAt(),
                after.allDay(),
                null,
                draft.location(),
                null,
                draft.categoryId(),
                false,
                null,
                null,
                null,
                false);
    }

    /**
     * 이번 회차만의 모습. 기준은 <b>그 회차의 지금 모습</b>({@code now}, 옮긴 회차면 옮긴 시각)이고 시간대는 일정 자신의 것이다. 새
     * 이름·장소는 이 회차만의 것이 되고, 말하지 않았으면 이 회차에 이미 둔 것({@code existing})을 지킨다.
     *
     * @throws AllDayTimeShiftException 종일 회차에 분 이동만 왔다
     * @throws InvalidScheduleTimeRangeException 끝이 시작보다 앞선다
     */
    ReviseOccurrence.Change occurrenceChange(ScheduleOccurrence now, Optional<OccurrenceOverride> existing) {
        if (draft.refusesMinuteShiftOn(now.allDay())) {
            throw new AllDayTimeShiftException(current.id());
        }
        ScheduleDraft.Times after =
                draft.timesAfter(new ScheduleDraft.Times(now.startAt(), now.endAt(), now.allDay()), current.timezone());
        requireEndAfterStart(after);
        String title = draft.newTitle() != null
                ? draft.newTitle()
                : existing.map(OccurrenceOverride::title).orElse(null);
        String location = draft.location() != null
                ? draft.location()
                : existing.map(OccurrenceOverride::location).orElse(null);
        return new ReviseOccurrence.Change(after.startAt(), after.endAt(), after.allDay(), title, location);
    }

    /**
     * 끝이 시작보다 앞서면 저장과 같은 예외로 거절한다. 시각 있는 일정은 저장이 어차피 막지만, 종일로 읽은 "그 날짜까지"가 시작 날보다
     * 앞이면(끝 = 시작) 저장은 하루도 차지하지 않는 종일을 받아 버린다 — 제안 때 확인 사유로 붙잡은 모양이고(결정 8), 수락해도 반영하지
     * 않는다.
     */
    private static void requireEndAfterStart(ScheduleDraft.Times after) {
        if (after.endsBeforeStart()) {
            throw new InvalidScheduleTimeRangeException();
        }
    }
}
