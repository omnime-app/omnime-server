package com.jaeychoi.omnime.domain.team.schedule;

import java.util.Map;
import java.util.UUID;

/** 모임을 떠나는 사람이 만든 일정을 누구에게 넘기나. */
public sealed interface ScheduleManagers {

    /** 일정마다 가장 먼저 참여한 사람에게 — 내보내기, 되살리기에서 빠지는 사람. */
    static ScheduleManagers automatic() {
        return Automatic.INSTANCE;
    }

    /** 나가는 사람이 일정마다 고른 관리자. 고르지 않은 일정(지난 일정 등)은 일정 쪽이 가장 먼저 참여한 사람에게 넘긴다. */
    static ScheduleManagers chosen(Map<UUID, UUID> managerBySchedule) {
        return new Chosen(managerBySchedule);
    }

    enum Automatic implements ScheduleManagers {
        INSTANCE
    }

    /** @param managerBySchedule 일정 id → 새 관리자 */
    record Chosen(Map<UUID, UUID> managerBySchedule) implements ScheduleManagers {

        public Chosen {
            managerBySchedule = Map.copyOf(managerBySchedule);
        }
    }
}
