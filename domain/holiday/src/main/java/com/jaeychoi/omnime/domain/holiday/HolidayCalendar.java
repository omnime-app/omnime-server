package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

/**
 * 한 해의 답과, 그 답을 어디까지 믿을 수 있는지.
 *
 * <p>목록만 돌려주던 것을 이 타입으로 바꾼 이유는 <b>빈 목록의 뜻이 하나가 아니기</b> 때문이다.
 * 그 해에 공휴일이 없다는 뜻이 될 수 없고(어느 해에도 그런 해는 없다), 실제로는 "우리가 모른다"인데
 * 앱은 그것을 구별할 방법이 없었다.
 */
public record HolidayCalendar(int year, HolidayCoverage coverage, List<Holiday> holidays) {

    public HolidayCalendar {
        holidays = List.copyOf(holidays);
    }
}
