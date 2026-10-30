package com.jaeychoi.omnime.domain.roster.request;

import java.time.LocalDate;

/**
 * 신청 한 날.
 *
 * @param shiftId 원해요({@link RequestKind#SHIFT_WISH})의 근무 시간대. 다른 표시면 비어 있다
 */
public record RequestDay(LocalDate date, RequestKind kind, String shiftId) {}
