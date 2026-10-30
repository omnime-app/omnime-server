package com.jaeychoi.omnime.domain.roster.check;

import java.util.List;
import java.util.UUID;

/**
 * 맞바꾸기 — 그 사람이 그날 하던 근무({@code fromShiftId}·{@code fromPositionId})를 이 칸으로 옮긴다. 옮겨서 그 칸이 모자라게 되면
 * {@code fillers} 중 한 사람이 그 칸을 채운다(그때만 사람이 있다).
 */
public record SwapMove(String fromShiftId, String fromPositionId, List<UUID> fillers) {

    public SwapMove {
        fillers = List.copyOf(fillers);
    }
}
