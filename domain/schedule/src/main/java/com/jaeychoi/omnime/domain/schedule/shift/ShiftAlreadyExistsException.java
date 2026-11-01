package com.jaeychoi.omnime.domain.schedule.shift;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 같은 날 같은 시간대 근무가 이미 있다 — 409 {@code SHIFT_ALREADY_EXISTS}. 저장소가 그 시간대를 잠그고 먼저 보며(ShiftDayLock), 마지막 지킴은
 * DB의 제약 트리거({@code schedule_shifts_one_per_day}, 지연 검사)이고 저장소가 그 위반도 이것으로 바꿔 올린다. 시각을 옮기거나 시간대를 바꾸거나 되살릴 때 난다 —
 * 여러 날 만들기는 이것을 받아 그 날만 빼고 다시 넣는다.
 */
public class ShiftAlreadyExistsException extends DomainException {

    /** 이 이름의 제약(트리거가 올리는 유니크 위반)이 거절하면 이 예외다. */
    public static final String UNIQUE_INDEX = "schedule_shifts_one_per_day";

    /** 되살리기에서 났는가 — 문구가 다르다("이미 같은 근무가 있어 되살리지 못했어요."). */
    private final boolean restoring;

    public ShiftAlreadyExistsException(Throwable cause) {
        super("A shift with the same shift type already exists on that day", cause);
        this.restoring = false;
    }

    private ShiftAlreadyExistsException(boolean restoring) {
        super("A shift with the same shift type already exists on that day");
        this.restoring = restoring;
    }

    /** 지운 근무를 되살리려는데 그날 같은 시간대 근무가 이미 있다. */
    public static ShiftAlreadyExistsException onRestore() {
        return new ShiftAlreadyExistsException(true);
    }

    public boolean restoring() {
        return restoring;
    }
}
