package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;

import lombok.RequiredArgsConstructor;

/**
 * 일정의 제목이 남에게 보이는가 — 모임 일정이거나, 내가 함께하는 사람이거나(주인의 일정), 함께하는 사람이 있거나, 살아 있는 공유 링크가
 * 있으면(미리보기에 제목이 실린다) 보인다. 보이는 일정이 아니면 금칙어를 보지 않는다 — 내 캘린더에만 있는 글은 막지 않는다.
 */
@Component
@RequiredArgsConstructor
class ScheduleTextExposure {

    private final ResolveScheduleAccess scheduleAccess;
    private final ScheduleMembers members;
    private final ShareLinks links;
    private final ScheduleRepository schedules;
    private final Clock clock;

    boolean visibleToOthers(UUID userId, UUID scheduleId) {
        ScheduleAccess access = scheduleAccess.of(userId, scheduleId);
        if (access.teamPlace().isPresent() || !access.isOwner()) {
            return true;
        }
        return members.countsOf(List.of(scheduleId)).getOrDefault(scheduleId, 0) > 0
                || !links.liveLinksOf(scheduleId, clock.instant()).isEmpty();
    }

    /** 지금 제목. 보이지 않는 일정이면 {@link com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException}. */
    Optional<String> titleOf(UUID userId, UUID scheduleId) {
        ScheduleAccess access = scheduleAccess.of(userId, scheduleId);
        return schedules.findByIdAndUserId(scheduleId, access.ownerId()).map(Schedule::title);
    }
}
