package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 계열을 이렇게 고치면 어느 회차 예외가 사라지는지 — 저장하지 않고 본다. 새 앱이 "모든 회차" 저장 전에 "따로 바꾼 회차
 * N개가 원래대로 돌아가요"를 보여 주는 재료다(2026-09-25 결정 Q-A). 규칙은 실제 저장이 하는 정리와 같다
 * ({@link OccurrenceOverrides#reconciled}).
 */
@RequiredArgsConstructor
public class PreviewSeriesEdit {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;

    public Impact preview(UUID userId, UUID scheduleId, ScheduleUpdate update, ZoneId zone) {
        Schedule current = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        Schedule after = current.applying(update);
        OccurrenceOverrides existing = overrides.of(scheduleId);
        OccurrenceOverrides kept = existing.reconciled(current, after, zone);
        return new Impact(existing.all().stream()
                .filter(override -> kept.on(override.date()).isEmpty())
                .toList());
    }

    /** @param dropped 저장하면 사라질 예외(원래 날짜 순). 비었으면 아무것도 원래대로 돌아가지 않는다 */
    public record Impact(List<OccurrenceOverride> dropped) {}
}
