package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class UpdateSchedule {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryOwnership categories;

    /**
     * 읽고 고쳐 저장하는 일을 {@link ScheduleRepository#update}에 통째로 맡긴다. 여기서 읽어서 여기서
     * 저장하면 두 요청이 서로의 수정을 덮어쓴다 — 이유는 그 포트에 적어 뒀다.
     *
     * <p>카테고리 소유 확인은 그보다 <b>먼저</b> 한다. 남의 카테고리를 붙이려는 요청이라면 일정에는
     * 아무 일도 일어나지 않아야 하고, 확인이 실패해도 되돌릴 것이 없어야 한다.
     */
    public Schedule update(UUID userId, UUID id, ScheduleUpdate update) {
        if (update.categoryId() != null && !update.clearCategory()) {
            categories.requireOwned(userId, update.categoryId());
        }
        return schedules
                .update(id, userId, current -> current.applying(update))
                .orElseThrow(() -> new ScheduleNotFoundException(id));
    }
}
