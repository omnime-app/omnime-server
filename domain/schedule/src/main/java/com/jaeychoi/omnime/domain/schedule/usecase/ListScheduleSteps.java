package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStepProgress;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 화면이 읽을 단계를 꺼낸다.
 *
 * <p><b>목록에는 단계를 싣지 않는다.</b> 달력 칸에 뜨는 것은 "2/5" 두 숫자뿐이고, 서른 건×다섯 줄이면
 * 아무도 열어 보지 않을 값을 위해 응답이 커진다. 제목은 상세에서만 준다.
 */
@RequiredArgsConstructor
public class ListScheduleSteps {

    private final ScheduleSteps steps;

    public List<ScheduleStep> forSchedule(UUID scheduleId) {
        return steps.of(scheduleId);
    }

    public Map<UUID, ScheduleStepProgress> progress(Collection<UUID> scheduleIds) {
        return scheduleIds.isEmpty() ? Map.of() : steps.progressOf(scheduleIds);
    }
}
