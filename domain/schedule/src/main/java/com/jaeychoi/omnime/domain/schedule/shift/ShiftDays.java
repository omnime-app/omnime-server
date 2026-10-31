package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** 이미 있는 개인 근무의 날·시간대. 지운 일정은 빠진다 — 지운 근무와 같은 날 같은 시간대는 다시 넣을 수 있다. */
public interface ShiftDays {

    /** 그 시간대들의 {@code [from, to]} 안 근무 날. */
    Set<ShiftDayKey> taken(Collection<UUID> shiftTypeIds, LocalDate from, LocalDate to);
}
