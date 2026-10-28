package com.jaeychoi.omnime.domain.schedule.deletion;

import java.util.UUID;

/**
 * 일정을 지울 때 남기는 표식 — 누가·어떻게. 지운 때는 저장소가 적는다.
 *
 * @param by 지운 사람. 서버가 지웠으면(동기화) 비어 있다
 */
public record ScheduleDeletion(UUID by, ScheduleDeletedVia via) {

    public ScheduleDeletion {
        if (via == null) {
            throw new IllegalArgumentException("a deletion needs how it happened");
        }
    }

    public static ScheduleDeletion by(UUID userId, ScheduleDeletedVia via) {
        return new ScheduleDeletion(userId, via);
    }

    /** 서버의 동기화가 원본을 따라 지운다. */
    public static ScheduleDeletion bySync() {
        return new ScheduleDeletion(null, ScheduleDeletedVia.SYNC);
    }
}
