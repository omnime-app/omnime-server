package com.jaeychoi.omnime.domain.schedule.shift;

import java.util.List;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;

/** 만든 근무(날짜·시작 차례)와 뺀 날(이미 있던 날을 보낸 차례로, 그 뒤에 요청 안에서 두 번 온 날). */
public record ShiftBatchResult(List<Schedule> created, List<SkippedShift> skipped) {}
