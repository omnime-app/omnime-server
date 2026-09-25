package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * 이 사람이 이 일정에 어떤 자리로 닿는지. 소유자도 멤버도 아니면 지금처럼 404다 — 남의 일정이 있다는 사실을 감춘다.
 *
 * <p><b>사용자 경로(앱의 요청)만 여기를 지난다.</b> AI가 일정을 바꾸는 길은 소유자의 것만 고르므로(2026-09-25 결정)
 * 기존 유스케이스를 제 사용자 id로 그대로 부른다.
 */
@RequiredArgsConstructor
public class ResolveScheduleAccess {

    private final ScheduleMembers members;

    public ScheduleAccess of(UUID userId, UUID scheduleId) {
        return members.accessOf(scheduleId, userId).orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
