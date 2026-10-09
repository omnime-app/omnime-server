package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.Clock;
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
import com.jaeychoi.omnime.domain.schedule.sharing.link.LiveLinkSpan;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;

import lombok.RequiredArgsConstructor;

/**
 * 앱의 일정 상세. 소유자는 지금 그대로 보고, 함께하는 사람은 <b>자기 알림</b>으로 보고 종류 대신 소유자 종류의 성격만 받는다.
 *
 * <p>기기 캘린더와의 짝({@code externalCalendar})은 함께하는 사람에게 비워 보낸다 — 소유자의 기기가 만든 짝이라 그 사람의
 * 기기에는 없는 이벤트를 가리킨다. 그 사람에게 가린 칸(메모·장소)도 비운다.
 *
 * <p>모임 일정을 멤버 줄 없이 보는 사람(요청받음·신청 가능 등, {@link ScheduleAccess#isTeamVisitor()})은 알림 없이 본다.
 *
 * <p>소유자에게는 함께하는 사람이 없어도 켜진 링크가 있으면 "공유 중"이다 — 공유 관리와 요금제 한도가 세는 것과 같은 뜻이다.
 */
@RequiredArgsConstructor
public class ViewSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final ShareLinks links;
    private final Clock clock;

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
        HiddenFields hidden = HiddenFields.none();
        LiveLinkSpan liveLink = null;
        String ownerCategoryType = null;
        if (granted.isOwner()) {
            liveLink = links.liveLinkSpansOf(List.of(schedule.id()), clock.instant())
                    .get(schedule.id());
            if (granted.teamPlace().isPresent()) {
                // 모임 일정은 주인에게도 종류가 없다 — 성격은 일정에 적힌 것이다.
                ownerCategoryType =
                        members.ownerCategoryTypesOf(List.of(schedule.id())).get(schedule.id());
            }
        } else if (granted.isTeamVisitor()) {
            // 멤버 줄 없이 보는 모임 일정의 자리 — 알림도 가린 칸도 없다. 모임 일정에는 종류가 없고 성격만 있다.
            seen = new ScheduleMember(schedule.id(), userId, granted.role(), null, List.of(), null).sees(schedule);
            ownerCategoryType =
                    members.ownerCategoryTypesOf(List.of(schedule.id())).get(schedule.id());
        } else {
            ScheduleMember member =
                    members.find(schedule.id(), userId).orElseThrow(() -> new ScheduleNotFoundException(schedule.id()));
            seen = member.sees(schedule);
            hidden = member.hidden();
            ownerCategoryType =
                    members.ownerCategoryTypesOf(List.of(schedule.id())).get(schedule.id());
        }
        boolean shared = memberCount > 0 || liveLink != null || !granted.isOwner();
        LastEdit lastEdit = shared ? members.lastEditOf(schedule.id()).orElse(null) : null;
        return new ViewedSchedule(
                seen,
                granted,
                memberCount,
                lastEdit,
                members.versionOf(schedule.id()).orElse(null),
                liveLink,
                hidden,
                ownerCategoryType);
    }

    /**
     * 목록의 공유 표시. 공유 중인 일정만 결과에 있다 — 내가 공유한 것(함께하는 사람이나 켜진 링크가 있는 것)과 공유받은 것.
     * 목록 하나에 조회가 많아야 넷이다(사람 수, 내 일정이 섞였을 때 켜진 링크, 남의 일정이 섞였을 때 내 자리와 소유자 종류의
     * 성격).
     *
     * <p>함께하는 사람의 표시에는 그 사람에게 가린 칸이 들어 있다 — 목록 응답이 회차 예외·하위 작업 진행을 거를 때 쓴다.
     */
    public Map<UUID, SharingBadge> badgesOf(UUID userId, Collection<Schedule> listed) {
        if (listed.isEmpty()) {
            return Map.of();
        }
        Set<UUID> ids = listed.stream().map(Schedule::id).collect(Collectors.toSet());
        Map<UUID, Integer> counts = members.countsOf(ids);
        Set<UUID> owned = listed.stream()
                .filter(schedule -> schedule.userId().equals(userId))
                .map(Schedule::id)
                .collect(Collectors.toSet());
        Map<UUID, LiveLinkSpan> liveLinks = owned.isEmpty() ? Map.of() : links.liveLinkSpansOf(owned, clock.instant());
        boolean anyJoined = owned.size() < ids.size();
        Map<UUID, ScheduleMember> joined = anyJoined
                ? access
                        .grantedRoles(members.joinedBy(userId).stream()
                                .filter(member -> ids.contains(member.scheduleId()))
                                .toList())
                        .stream()
                        .collect(Collectors.toMap(ScheduleMember::scheduleId, member -> member))
                : Map.of();
        Map<UUID, String> ownerTypes = joined.isEmpty() ? Map.of() : members.ownerCategoryTypesOf(joined.keySet());
        Map<UUID, SharingBadge> badges = new HashMap<>();
        for (Schedule schedule : listed) {
            int memberCount = counts.getOrDefault(schedule.id(), 0);
            if (schedule.userId().equals(userId)) {
                LiveLinkSpan liveLink = liveLinks.get(schedule.id());
                if (memberCount > 0 || liveLink != null) {
                    badges.put(
                            schedule.id(),
                            new SharingBadge(ScheduleRole.OWNER, memberCount, liveLink, HiddenFields.none(), null));
                }
            } else if (joined.containsKey(schedule.id())) {
                ScheduleMember member = joined.get(schedule.id());
                badges.put(
                        schedule.id(),
                        new SharingBadge(
                                member.role(), memberCount, null, member.hidden(), ownerTypes.get(schedule.id())));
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
