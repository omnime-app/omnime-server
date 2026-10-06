package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCellCount;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;

/**
 * 칸별 가능 수를 센다(설계 5절의 셈 — 칸 하나짜리 묶음). 저장하지 않고 읽을 때 메모리에서 한 번 훑는다. 칸을 칠한 사람만 "가능"이고,
 * "없어요"·아직 안 고른 사람은 어느 칸에도 들지 않는다.
 */
public final class TimePollTally {

    private TimePollTally() {}

    /**
     * 후보 칸마다 칠한 사람, 후보 차례. 아무도 칠하지 않은 칸은 빠진다(앱이 0으로 그린다).
     *
     * @param members 물어본 사람, 이 차례로 사람을 늘어놓는다
     * @param cells 사람마다 칠한 칸
     * @param names 닉네임
     */
    public static List<TimePollCellCount> of(
            TimePoll poll, List<TimePollMember> members, Map<UUID, Set<TimePollCell>> cells, Map<UUID, String> names) {
        List<TimePollCellCount> counts = new ArrayList<>();
        for (TimePollCell candidate : poll.candidates()) {
            List<TimePollPerson> available = members.stream()
                    .map(TimePollMember::userId)
                    .filter(userId -> cells.getOrDefault(userId, Set.of()).contains(candidate))
                    .map(userId -> new TimePollPerson(userId, names.get(userId)))
                    .toList();
            if (!available.isEmpty()) {
                counts.add(new TimePollCellCount(candidate, available));
            }
        }
        return counts;
    }
}
