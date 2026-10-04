package com.jaeychoi.omnime.domain.schedule.conflict;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 반복 칸이 서로 맞지 않는다 — 반복하지 않는데 반복 끝을 적었거나, 매주가 아닌데 요일을 적었다. 일정 저장은 이런 칸을 조용히 버리지만, 겹침
 * 확인은 보낸 시간 그대로 답해야 하므로 버리지 않고 거절한다 — 버리면 묻지 않은 시간을 확인하고 "없어요"라고 답한다.
 */
public class InconsistentRecurrenceException extends DomainException {

    public InconsistentRecurrenceException(String message) {
        super(message);
    }
}
