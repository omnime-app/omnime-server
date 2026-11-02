package com.jaeychoi.omnime.app.api.config;

import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftSettings;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.AllDayTimeShiftException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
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
     * <b>기념일(해마다 도는 종일 일정)에 시각을 말한 변경은 종일로 남긴다</b>(2026-09-29 결정 13) — 시각은 버리고, 날짜를 말했으면 그 날짜로
     * 옮긴다({@link ScheduleDraft#keepingAllDay}). 제안 때 {@code ANNIVERSARY_TIME}으로 묻고, 수락하면 이 모양이다. 다른 반복 종일(매일·매주)은
     * 규칙대로 시각 일정이 된다.
     */
    ProposalScheduleChange {
        if (current.recurrence() == ScheduleRecurrence.YEARLY
                && current.allDay()
                && draft.unsetsAllDay(current.timezone())) {
            draft = draft.keepingAllDay(current.timezone());
        }
    }

    /**
     * 계열(그 일정)에 적을 수정. <b>바뀐 값만 얹는다</b> — 시각은 계산한 뒤의 값 그대로이고(같으면 같은 값), 제목·장소·종류는 말했을
     * 때만 온다. 함께 바꾸는 설정({@link DraftSettings} — 알림·메모·색·시간대·카테고리 빼기·반복 끝 지우기·기념일 칸)도 말했을 때만
     * 온다. 메모 붙이기는 <b>지금 메모</b> 뒤에 붙인다.
     *
     * <p><b>매주 계열을 날짜째 옮기면 요일 목록도 같은 날 수만큼 옮긴다</b>(2026-09-29 결정 9) — "매주 월 회의 이틀 뒤로"가 첫 회차만
     * 수요일로 가고 나머지는 월요일에 남았다. 날은 {@code occurrenceZone}(회차 키를 세는 사용자 시간대)에서 센다. 따로 옮기거나 지운
     * 회차는 저장소가 계열 저장과 같은 트랜잭션에서 같은 날 수만큼 옮긴다({@code OccurrenceOverrides#reconciled}).
     *
     * <p><b>새 주기를 말했으면 주기·요일·끝나는 날을 그것으로 바꾼다</b>(5-2). 요일은 말한 요일이고(매주가 아니거나 말하지 않았으면
     * 빈 목록 — 시작 요일이 곧 반복 요일), 끝나는 날을 말하지 않았으면 지금 끝나는 날을 지운다(새 주기는 새 반복이다).
     *
     * @throws AllDayTimeShiftException 종일 일정에 분 이동만 왔다
     * @throws InvalidScheduleTimeRangeException 끝이 시작보다 앞선다({@link ScheduleDraft.Times#endsBeforeStart})
     */
    ScheduleUpdate seriesUpdate(ZoneId occurrenceZone) {
        if (draft.refusesMinuteShiftOn(current.allDay())) {
            throw new AllDayTimeShiftException(current.id());
        }
        // 날짜·시각은 일정 자신의 시간대에서 읽는다(ScheduleDraft#startMovedFrom).
        ScheduleDraft.Times after = draft.timesAfter(
                new ScheduleDraft.Times(current.startAt(), current.endAt(), current.allDay()), current.timezone());
        requireEndAfterStart(after);
        DraftSettings settings = draft.settings();
        return new ScheduleUpdate(
                draft.newTitle(),
                settings.notesAfter(current.description()),
                after.startAt(),
                after.endAt(),
                after.allDay(),
                settings.timezone(),
                draft.location(),
                settings.color(),
                draft.categoryId(),
                settings.clearCategory(),
                settings.reminders(),
                newRecurrence(),
                newRecurrence() != null ? draft.recurrenceWeekdays() : shiftedWeekdays(after, occurrenceZone),
                settings.anniversarySinceYear(),
                settings.milestoneDays(),
                newRecurrence() != null ? draft.recurrenceEndAt() : null,
                (newRecurrence() != null && draft.recurrenceEndAt() == null) || settings.clearRepeatUntil(),
                null,
                false,
                null,
                lunarEdit(after, settings));
    }

    /**
     * 음력 날로 옮기자는 변경이면 그 음력 날을 새 시작 날(일정 시간대)과 반복에 맞춰 적는다 — 양력 일정이면 음력 일정이 된다. 음력을 말하지 않은
     * 변경은 그대로 두기({@link LunarEdit#KEEP})다: 음력 일정의 날을 양력으로 옮기면 일정이 새 날의 음력 날을 따른다({@code Schedule#applying},
     * 묵은 음력 줄이 남지 않는다).
     */
    private LunarEdit lunarEdit(ScheduleDraft.Times after, DraftSettings settings) {
        if (draft.lunar() == null) {
            return LunarEdit.KEEP;
        }
        ZoneId zone = current.timezone();
        if (settings.timezone() != null && ZoneId.getAvailableZoneIds().contains(settings.timezone())) {
            zone = ZoneId.of(settings.timezone());
        }
        ScheduleRecurrence recurrence = newRecurrence() != null ? newRecurrence() : current.recurrence();
        return LunarEdit.set(LunarTableFit.scheduleOf(draft.lunar())
                .fittedTo(after.startAt().atZoneSameInstant(zone).toLocalDate(), recurrence));
    }

    /**
     * 설정만 적는 계열 수정 — "이번 회차만" 변경에 함께 온 설정이다. 설정은 회차마다 다를 수 없어 계열에 적는다(시각·이름·장소는 그 회차에).
     */
    ScheduleUpdate settingsUpdate() {
        DraftSettings settings = draft.settings();
        return new ScheduleUpdate(
                null,
                settings.notesAfter(current.description()),
                null,
                null,
                null,
                settings.timezone(),
                null,
                settings.color(),
                null,
                settings.clearCategory(),
                settings.reminders(),
                null,
                null,
                settings.anniversarySinceYear(),
                settings.milestoneDays(),
                null,
                settings.clearRepeatUntil(),
                null,
                false);
    }

    /** 바꿀 새 주기. 말하지 않았으면 {@code null}("그대로")이다. */
    private ScheduleRecurrence newRecurrence() {
        return draft.recurrence() == DraftRecurrence.NONE
                ? null
                : ScheduleRecurrence.valueOf(draft.recurrence().name());
    }

    /** 옮긴 요일 목록. 매주가 아니거나, 요일을 적지 않았거나, 날짜가 그대로(또는 7일의 배수)면 {@code null}("그대로")이다. */
    private List<Integer> shiftedWeekdays(ScheduleDraft.Times after, ZoneId occurrenceZone) {
        if (current.recurrence() != ScheduleRecurrence.WEEKLY
                || current.recurrenceWeekdays().isEmpty()
                || current.startAt() == null) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(
                current.startAt().atZoneSameInstant(occurrenceZone).toLocalDate(),
                after.startAt().atZoneSameInstant(occurrenceZone).toLocalDate());
        return days % 7 == 0 ? null : current.weekdaysShiftedBy(days);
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
