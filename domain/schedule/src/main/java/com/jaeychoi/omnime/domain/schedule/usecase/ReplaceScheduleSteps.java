package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.exception.TooManyScheduleStepsException;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 단계 목록을 통째로 바꾼다.
 *
 * <p>순서는 <b>받은 차례가 곧 순서다.</b> 클라이언트가 보낸 {@code sortOrder}를 믿으면 빠진 번호와
 * 겹친 번호가 그대로 들어와 유니크 제약에 걸린다 — 화면이 보여준 차례가 사용자가 정한 것이다.
 */
@RequiredArgsConstructor
public class ReplaceScheduleSteps {

    /**
     * 한 일정이 담을 수 있는 단계 수. <b>쉰 개면 그것은 단계가 아니라 다른 일정이다</b> — 상한이 없으면
     * 실수 한 번으로 한 일정에 수천 행이 달린다.
     */
    static final int MAX_STEPS = 50;

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;

    public List<ScheduleStep> replace(UUID userId, UUID scheduleId, List<String> titles) {
        if (schedules.findByIdAndUserId(scheduleId, userId).isEmpty()) {
            throw new ScheduleNotFoundException(scheduleId);
        }
        if (titles.size() > MAX_STEPS) {
            throw new TooManyScheduleStepsException(MAX_STEPS);
        }

        List<ScheduleStep> replaced = IntStream.range(0, titles.size())
                .mapToObj(index -> new ScheduleStep(UUID.randomUUID(), titles.get(index), index, null))
                .toList();
        steps.replace(scheduleId, replaced);
        return replaced;
    }
}
