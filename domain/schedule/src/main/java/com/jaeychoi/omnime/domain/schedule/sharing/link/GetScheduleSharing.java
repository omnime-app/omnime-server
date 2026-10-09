package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

import lombok.RequiredArgsConstructor;

/**
 * 한 일정의 공유 화면. 소유자는 사람·켜진 링크·한도를, 멤버는 사람만 본다. 남에게는 404다. 사람 줄의 "어느 링크로 들어왔나"(링크
 * 이름)는 소유자에게만 싣는다.
 */
@RequiredArgsConstructor
public class GetScheduleSharing {

    private final ResolveScheduleAccess access;
    private final ScheduleMembers members;
    private final ShareLinks links;
    private final SharingAllowances allowances;
    private final Clock clock;

    public ScheduleSharing get(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        List<ScheduleMember> joined = access.grantedRoles(members.membersOf(scheduleId));
        List<UUID> ids = new ArrayList<>();
        ids.add(granted.ownerId());
        joined.forEach(member -> ids.add(member.userId()));
        Map<UUID, String> names = members.nicknamesOf(ids);
        Map<UUID, String> labels = granted.isOwner() && !joined.isEmpty() ? links.labelsOf(scheduleId) : Map.of();
        List<SharedMember> people = new ArrayList<>();
        people.add(new SharedMember(granted.ownerId(), names.get(granted.ownerId()), ScheduleRole.OWNER, null));
        joined.forEach(member -> people.add(new SharedMember(
                member.userId(),
                names.get(member.userId()),
                member.role(),
                member.joinedAt(),
                member.joinedVia() == null ? null : labels.get(member.joinedVia()))));
        if (!granted.isOwner()) {
            return new ScheduleSharing(granted, people, List.of(), null);
        }
        return new ScheduleSharing(
                granted, people, links.liveLinksOf(scheduleId, clock.instant()), allowances.of(granted.ownerId()));
    }
}
