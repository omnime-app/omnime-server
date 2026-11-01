package com.jaeychoi.omnime.domain.schedule.shift;

import java.time.LocalDate;
import java.util.UUID;

/** 같은 날 같은 시간대 — 제약 트리거 {@code schedule_shifts_one_per_day}의 열쇠(시간대·날, 개인 시간대는 종류 곧 사람에 딸린다)와 같다. */
public record ShiftDayKey(UUID shiftTypeId, LocalDate date) {}
