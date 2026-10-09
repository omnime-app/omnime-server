package com.jaeychoi.omnime.app.api.config;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.category.CategoryType;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

import lombok.RequiredArgsConstructor;

/**
 * 멤버 표에서 편집자 자리를 골라 그 일정을 보는 사람의 모습으로 읽는다. 참여자 편집이 꺼진 모임 일정의 참여자는 체크만 하는 자리라
 * 빠진다({@link TeamScheduleRecords#grantedRoles}) — 고칠 수 없는 일정을 대상으로 내밀면 수락이 403으로 끝난다.
 */
@RequiredArgsConstructor
final class MemberSharedTargetSchedules implements SharedTargetSchedules {

    private final ScheduleMembers members;
    private final JoinedScheduleQueries joined;
    private final TeamScheduleRecords teamRecords;

    /** 모임 일정을 모르는 조립(시험). */
    MemberSharedTargetSchedules(ScheduleMembers members, JoinedScheduleQueries joined) {
        this(members, joined, TeamScheduleRecords.NONE);
    }

    @Override
    public List<SharedTarget> editableBy(UUID userId) {
        Map<UUID, ScheduleMember> editing = teamRecords.grantedRoles(members.joinedBy(userId)).stream()
                .filter(member -> member.role() == ScheduleRole.EDITOR)
                .collect(Collectors.toMap(ScheduleMember::scheduleId, Function.identity()));
        if (editing.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> kinds = members.ownerCategoryTypesOf(editing.keySet());
        return joined.findAllByIdIn(editing.keySet()).stream()
                .filter(schedule -> schedule.status() == ScheduleStatus.ACTIVE && !schedule.isReadOnly())
                .map(schedule -> {
                    ScheduleMember member = editing.get(schedule.id());
                    return new SharedTarget(
                            member.sees(schedule),
                            member.hidden().hides(HiddenField.MEMO),
                            CategoryType.TODO.name().equals(kinds.get(schedule.id())));
                })
                .toList();
    }
}
