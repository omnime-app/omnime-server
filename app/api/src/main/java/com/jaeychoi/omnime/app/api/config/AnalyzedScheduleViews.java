package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;

import lombok.RequiredArgsConstructor;

/**
 * AI 대화의 분석 턴이 가리키는 일정의 <b>지금</b> 모습(제목·시각) — 부른 사람이 보는 모습으로. 분석을 누른 뒤 바뀌었으면 바뀐 것이고,
 * 지워졌거나 이제 볼 수 없는 일정(함께하기에서 빠졌다)은 결과에 없다. {@code domain:interpretation}은 일정을 모르므로 둘을 함께 아는
 * 여기서 읽는다.
 *
 * <p><b>한 페이지를 한 번에 읽는다.</b> 소유한 일정 한 번, 남은 것이 있으면 멤버 표 한 번과 함께하는 일정 한 번이다 — 턴마다
 * {@code ViewSchedule}로 열면 한 페이지가 N+1이다. 함께하는 일정은 목록과 같은 길({@link ScheduleMember#sees})로 그 사람의 모습이
 * 된다. 제목은 가리는 칸이 아니라 소유자와 같다.
 */
@RequiredArgsConstructor
public final class AnalyzedScheduleViews {

    private final ScheduleRepository schedules;
    private final ScheduleMembers members;
    private final JoinedScheduleQueries joined;

    /** 일정 id → 부른 사람이 보는 일정. 볼 수 없는 일정은 키가 없다. */
    public Map<UUID, Schedule> seenBy(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Schedule> seen = new HashMap<>();
        schedules.findAllByIdInAndUserId(scheduleIds, userId).forEach(owned -> seen.put(owned.id(), owned));
        Set<UUID> rest =
                scheduleIds.stream().filter(id -> !seen.containsKey(id)).collect(Collectors.toSet());
        if (rest.isEmpty()) {
            return seen;
        }
        Map<UUID, ScheduleMember> joining = members.joinedBy(userId).stream()
                .filter(member -> rest.contains(member.scheduleId()))
                .collect(Collectors.toMap(ScheduleMember::scheduleId, Function.identity()));
        if (joining.isEmpty()) {
            return seen;
        }
        for (Schedule theirs : joined.findAllByIdIn(joining.keySet())) {
            seen.put(theirs.id(), joining.get(theirs.id()).sees(theirs));
        }
        return seen;
    }
}
