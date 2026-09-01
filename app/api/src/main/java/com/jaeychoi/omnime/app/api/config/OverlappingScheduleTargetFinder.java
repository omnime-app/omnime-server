package com.jaeychoi.omnime.app.api.config;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetFinder;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 변경·취소가 가리킬 후보를 기간으로 좁혀 꺼낸다. {@code domain:interpretation}과
 * {@code domain:schedule}을 엮는 자리라 {@code app:api}에 둔다.
 *
 * <p>기간으로만 거른다. <b>의미로 재는 일은 도메인이 한다</b> — 기간은 인덱스가 하는 것이 싸고, 어느
 * 것이 답인지를 정하는 규칙은 한 곳에 모여 있어야 한다.
 */
@RequiredArgsConstructor
final class OverlappingScheduleTargetFinder implements ScheduleTargetFinder {

    private final ScheduleRepository schedules;

    @Override
    public List<ScheduleTargetCandidate> findCandidates(UUID userId, OffsetDateTime from, OffsetDateTime to) {
        return schedules.findOverlapping(userId, from, to).stream()
                .map(OverlappingScheduleTargetFinder::toCandidate)
                .toList();
    }

    /** 손으로 만든 일정에는 출처가 없다. 그때는 출처 항이 0이 되고 제목과 시각이 판정을 이끈다. */
    private static ScheduleTargetCandidate toCandidate(Schedule schedule) {
        ScheduleOrigin origin = schedule.origin();
        return new ScheduleTargetCandidate(
                schedule.id(),
                schedule.title(),
                schedule.startAt(),
                origin != null && origin.isPresent() ? origin.platform() : null);
    }
}
