package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.List;

/**
 * 답 하나 — 통째로 갈아 끼운다. 칸 목록이거나 "되는 때가 없어요"({@code none})다. 둘 다이거나 둘 다 아니면 받지 않는다.
 *
 * @param cells 칠한 칸. 같은 칸은 한 번으로 센다
 */
public record TimePollReply(boolean none, List<TimePollCell> cells) {

    public TimePollReply {
        cells = cells == null ? List.of() : List.copyOf(cells);
    }

    public static TimePollReply nothingWorks() {
        return new TimePollReply(true, List.of());
    }

    public static TimePollReply of(List<TimePollCell> cells) {
        return new TimePollReply(false, cells);
    }
}
