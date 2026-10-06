package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.util.List;

/**
 * 정할 수 있는 묶음 하나(설계 5절) — 시간대 투표는 시작부터 소요 시간만큼의 30분 칸, 하루 종일 투표는 이어진 소요 일수만큼의 날.
 *
 * @param cells 묶음의 칸, 이른 차례. 비어 있지 않다
 */
public record TimePollBlock(List<TimePollCell> cells) {

    public TimePollBlock {
        cells = List.copyOf(cells);
        if (cells.isEmpty()) {
            throw new IllegalArgumentException("a block has at least one cell");
        }
    }

    public TimePollCell start() {
        return cells.getFirst();
    }

    public TimePollCell last() {
        return cells.getLast();
    }
}
