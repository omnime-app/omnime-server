package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 앱의 일정 상세. 소유자는 지금 그대로 보고, 함께하는 사람은 <b>자기 카테고리·알림</b>으로 본다.
 *
 * <p>기기 캘린더와의 짝({@code externalCalendar})은 함께하는 사람에게 비워 보낸다 — 소유자의 기기가 만든 짝이라 그 사람의
 * 기기에는 없는 이벤트를 가리킨다.
 */
@RequiredArgsConstructor
public class ViewSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;

    public ViewedSchedule view(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, granted.ownerId())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        return viewedBy(userId, granted, schedule);
    }

    /** 방금 고친 일정을 그 사람의 모습으로. 다시 읽지 않는다. */
    public ViewedSchedule viewedBy(UUID userId, Schedule schedule) {
        return viewedBy(userId, access.of(userId, schedule.id()), schedule);
    }

    private ViewedSchedule viewedBy(UUID userId, ScheduleAccess granted, Schedule schedule) {
        int memberCount = members.countsOf(List.of(schedule.id())).getOrDefault(schedule.id(), 0);
        Schedule seen = schedule;
        if (!granted.isOwner()) {
            ScheduleMember member =
                    members.find(schedule.id(), userId).orElseThrow(() -> new ScheduleNotFoundException(schedule.id()));
            seen = member.sees(schedule);
        }
        boolean shared = memberCount > 0 || !granted.isOwner();
        LastEdit lastEdit = shared ? members.lastEditOf(schedule.id()).orElse(null) : null;
        return new ViewedSchedule(
                seen,
                granted,
                memberCount,
                lastEdit,
                members.versionOf(schedule.id()).orElse(null));
    }

    /**
     * 목록의 공유 표시. 공유 중인 일정만 결과에 있다 — 내가 공유한 것(함께하는 사람이 있는 것)과 공유받은 것. 목록 하나에
     * 조회 둘이다(사람 수, 그리고 남의 일정이 섞였을 때만 내 자리).
     */
    public Map<UUID, SharingBadge> badgesOf(UUID userId, Collection<Schedule> listed) {
        if (listed.isEmpty()) {
            return Map.of();
        }
        Set<UUID> ids = listed.stream().map(Schedule::id).collect(Collectors.toSet());
        Map<UUID, Integer> counts = members.countsOf(ids);
        boolean anyJoined =
                listed.stream().anyMatch(schedule -> !schedule.userId().equals(userId));
        Map<UUID, ScheduleRole> joinedRoles = anyJoined
                ? members.joinedBy(userId).stream()
                        .filter(member -> ids.contains(member.scheduleId()))
                        .collect(Collectors.toMap(ScheduleMember::scheduleId, ScheduleMember::role))
                : Map.of();
        Map<UUID, SharingBadge> badges = new HashMap<>();
        for (Schedule schedule : listed) {
            int memberCount = counts.getOrDefault(schedule.id(), 0);
            if (schedule.userId().equals(userId)) {
                if (memberCount > 0) {
                    badges.put(schedule.id(), new SharingBadge(ScheduleRole.OWNER, memberCount));
                }
            } else if (joinedRoles.containsKey(schedule.id())) {
                badges.put(schedule.id(), new SharingBadge(joinedRoles.get(schedule.id()), memberCount));
            }
        }
        return badges;
    }

    /** 닉네임. 응답이 "‘민수’님이 공유한 일정이에요"·"마지막 수정 · 민수"를 그린다. */
    public Map<UUID, String> nicknamesOf(ViewedSchedule viewed) {
        List<UUID> ids = viewed.lastEdit() == null
                ? List.of(viewed.access().ownerId())
                : List.of(viewed.access().ownerId(), viewed.lastEdit().userId());
        return members.nicknamesOf(ids);
    }
}
