package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.function.Supplier;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;

/**
 * 같은 날 같은 시간대 근무를 DB가 거절한 것({@code ux_schedules_shift_day})을 도메인 예외로 옮긴다. 다른 제약 위반은 그대로 올린다 —
 * 어느 제약이었는지는 이름으로만 가른다(드라이버 문장은 읽지 않는다).
 */
final class ShiftDayConflict {

    private ShiftDayConflict() {}

    static <T> T translated(Supplier<T> write) {
        try {
            return write.get();
        } catch (DataIntegrityViolationException refused) {
            if (isShiftDay(refused)) {
                throw new ShiftAlreadyExistsException(refused);
            }
            throw refused;
        }
    }

    static boolean isShiftDay(Throwable refused) {
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && ShiftAlreadyExistsException.UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
