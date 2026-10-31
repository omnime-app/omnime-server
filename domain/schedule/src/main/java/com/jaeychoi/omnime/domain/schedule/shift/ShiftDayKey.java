package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.util.UUID;

/** 같은 날 같은 시간대 — 부분 유니크 인덱스 {@code ux_schedules_shift_day}의 열쇠와 같다. */
public record ShiftDayKey(UUID shiftTypeId, LocalDate date) {}
