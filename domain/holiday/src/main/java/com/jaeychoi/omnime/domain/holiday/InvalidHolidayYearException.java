package com.jaeychoi.omnime.domain.holiday;

import com.jaeychoi.omnime.support.common.DomainException;

/**
 * 달력이 그릴 수 있는 범위 밖의 연도다. 빈 목록으로 답하지 않고 거절하는 이유는, 오타 난 연도에 200을
 * 돌려주면 클라이언트가 "그 해에는 공휴일이 없다"로 읽고 조용히 잘못된 달력을 그리기 때문이다.
 */
public class InvalidHolidayYearException extends DomainException {

    public InvalidHolidayYearException(String message) {
        super(message);
    }
}
