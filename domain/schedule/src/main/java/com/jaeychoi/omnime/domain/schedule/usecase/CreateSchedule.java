package com.jaeychoi.omnime.domain.schedule.usecase;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateSchedule {

    private final ScheduleRepository schedules;
    private final ScheduleCategoryOwnership categories;

    public Schedule create(UUID userId, NewSchedule input) {
        requireOwnedCategory(userId, input);
        return schedules.save(Schedule.create(userId, input));
    }

    /**
     * 사용자가 수락한 AI 제안으로 만든다. 출처는 {@link ScheduleSource#AI}이고 원본 해석 id를 남긴다.
     * {@code origin}은 메신저에서 온 제안일 때만 채워진다.
     */
    public Schedule createFromInterpretation(
            UUID userId, NewSchedule input, UUID interpretationId, ScheduleOrigin origin) {
        requireOwnedCategory(userId, input);
        return schedules.save(Schedule.createFromInterpretation(userId, input, interpretationId, origin));
    }

    /**
     * 카테고리를 고르지 않은 일정이 정상이므로 없을 때는 확인하지 않는다. 수락 경로도 한 번 더
     * 지나가는데, 그쪽 확인은 제안이 정한 카테고리를 보는 것이고 여기는 실제로 저장될 값을 본다 —
     * 확인을 거치지 않는 생성 경로가 하나도 없어야 이 규칙이 규칙이 된다.
     */
    private void requireOwnedCategory(UUID userId, NewSchedule input) {
        if (input.categoryId() != null) {
            categories.requireOwned(userId, input.categoryId());
        }
    }
}
