package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateSchedule {

    private final ScheduleRepository schedules;

    public Schedule create(UUID userId, NewSchedule input) {
        return schedules.save(Schedule.create(userId, input));
    }

    /** 사용자가 수락한 AI 제안으로 만든다. 출처는 {@link ScheduleSource#AI}이고 원본 해석 id를 남긴다. */
    public Schedule createFromInterpretation(UUID userId, NewSchedule input, UUID interpretationId) {
        return schedules.save(Schedule.createFromInterpretation(userId, input, interpretationId));
    }
}
