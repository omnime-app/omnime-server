package com.jaeychoi.omnime.domain.schedule.model;

import java.util.UUID;

/**
 * 일정 하나의 저장된 의미 벡터. 아직 뜨지 않았거나 다른 모델로 뜬 것이면 {@code vector}가 비어 있다 — 그 행을
 * 빼지 않고 싣는 이유는 부르는 쪽이 그 자리에서 채울 수 있게 하려는 것이다.
 *
 * @param version 이 행을 읽을 때의 일정 버전. 그 자리에서 채울 때 저장의 기준이다
 */
public record ScheduleMatchVector(UUID scheduleId, long version, float[] vector) {

    public boolean missing() {
        return vector == null;
    }
}
