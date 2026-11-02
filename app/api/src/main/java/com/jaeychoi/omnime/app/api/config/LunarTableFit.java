package com.jaeychoi.omnime.app.api.config;

import java.time.LocalDate;
import java.util.Optional;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftLunar;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarCalendarKind;
import com.jaeychoi.omnime.domain.schedule.lunar.LunarOutOfRangeException;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 제안의 음력 날({@link DraftLunar}, {@code domain:interpretation})과 일정의 음력 날({@link ScheduleLunar}, {@code domain:schedule})을 잇는다 — 두
 * 도메인은 서로를 모르고 음력 달 자료는 일정 쪽에만 있다. 맞추는 규칙은 {@link ScheduleLunar#fittedTo} 하나다: 매년은 말한 그대로, 한 번뿐인
 * 일정은 그 날 정확히, 매월은 그 날의 달, 날을 옮긴 뒤면 새 날을 따른다.
 */
public final class LunarTableFit implements DraftLunar.Fit {

    public static final LunarTableFit INSTANCE = new LunarTableFit();

    private LunarTableFit() {}

    /**
     * 그 양력 날에서 시작하는 그 반복에 맞춘 음력 날. 자료 범위 밖이거나 모르는 달력이면 비어 있다(양력으로 남긴다).
     */
    @Override
    public Optional<DraftLunar> fit(DraftLunar lunar, LocalDate day, DraftRecurrence recurrence) {
        if (lunar == null || LunarCalendarKind.named(lunar.calendar()).isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(draftOf(scheduleOf(lunar).fittedTo(day, ScheduleRecurrence.valueOf(recurrence.name()))));
        } catch (LunarOutOfRangeException outside) {
            return Optional.empty();
        }
    }

    /** 일정 쪽 모양으로. 모르는 달력이면 {@code LunarCalendarUnsupportedException}이다. */
    public static ScheduleLunar scheduleOf(DraftLunar lunar) {
        return new ScheduleLunar(LunarCalendarKind.require(lunar.calendar()), lunar.month(), lunar.day(), lunar.leap());
    }

    public static DraftLunar draftOf(ScheduleLunar lunar) {
        return new DraftLunar(lunar.calendar().name(), lunar.month(), lunar.day(), lunar.leap());
    }
}
