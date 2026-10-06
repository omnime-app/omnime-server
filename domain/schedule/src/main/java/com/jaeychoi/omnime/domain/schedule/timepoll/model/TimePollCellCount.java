package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.List;

/**
 * 칸 하나에 되는 사람들 — "다른 시간 직접 고르기" 화면의 색 칸.
 *
 * @param available 그 칸을 칠한 사람, 물어본 차례
 */
public record TimePollCellCount(TimePollCell cell, List<TimePollPerson> available) {

    public TimePollCellCount {
        available = List.copyOf(available);
    }

    public int count() {
        return available.size();
    }
}
