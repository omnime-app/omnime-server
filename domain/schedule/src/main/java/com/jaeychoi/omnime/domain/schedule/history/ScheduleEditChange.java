package com.jaeychoi.omnime.domain.schedule.history;

/**
 * 바뀐 칸 하나. 앞·뒤가 비어 있으면 "없었다"·"없어졌다"이고, 메모·코스는 늘 비어 있다(바뀌었다는 것만 적는다).
 *
 * @param before 바꾸기 전. 비어 있을 수 있다
 * @param after 바꾼 뒤. 비어 있을 수 있다
 */
public record ScheduleEditChange(ScheduleEditField field, ScheduleEditValue before, ScheduleEditValue after) {

    public ScheduleEditChange {
        if (field == null) {
            throw new IllegalArgumentException("a change needs its field");
        }
    }
}
