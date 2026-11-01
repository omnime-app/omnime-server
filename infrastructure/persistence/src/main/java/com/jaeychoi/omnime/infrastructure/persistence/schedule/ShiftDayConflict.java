package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.sql.SQLException;
import java.util.function.Supplier;

import org.hibernate.exception.ConstraintViolationException;

import com.jaeychoi.omnime.domain.schedule.shift.ShiftAlreadyExistsException;

/**
 * 같은 날 같은 시간대 근무를 DB가 거절한 것(제약 트리거 {@code schedule_shifts_one_per_day})을 도메인 예외로 옮긴다. 다른 제약 위반은 그대로 올린다.
 *
 * <p>트리거는 지연 검사라 문장에서가 아니라 커밋에서 거절할 수 있다 — 그때는 데이터 무결성 예외가 아니라 커밋 실패로 올라오므로 원인 사슬을 끝까지 본다.
 * 어느 제약이었는지는 이름으로만 가른다: Hibernate가 뽑은 제약 이름, 아니면 SQLSTATE 23505(유니크 위반)와 그 트리거가 문구에 적는 제약 이름(우리
 * 트리거가 쓰는 문구다 — 드라이버가 만든 문장을 해석하지 않는다).
 */
final class ShiftDayConflict {

    private static final String QUOTED = "\"" + ShiftAlreadyExistsException.UNIQUE_INDEX + "\"";

    private ShiftDayConflict() {}

    static <T> T translated(Supplier<T> write) {
        try {
            return write.get();
        } catch (RuntimeException refused) {
            if (isShiftDay(refused)) {
                throw new ShiftAlreadyExistsException(refused);
            }
            throw refused;
        }
    }

    static boolean isShiftDay(Throwable refused) {
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) {
            if (cause instanceof ShiftAlreadyExistsException) {
                return false;
            }
            if (cause instanceof ConstraintViolationException violation
                    && ShiftAlreadyExistsException.UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName())) {
                return true;
            }
            if (cause instanceof SQLException sql
                    && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null
                    && sql.getMessage().contains(QUOTED)) {
                return true;
            }
        }
        return false;
    }
}
