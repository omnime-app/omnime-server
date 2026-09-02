package com.jaeychoi.omnime.domain.holiday;

import java.util.Collection;
import java.util.List;

public interface HolidayRepository {

    /** 그 해의 공휴일 전부. 날짜 오름차순이고, 같은 날에 둘이면 이름 오름차순이다. */
    List<Holiday> findByCountryAndYear(HolidayCountry country, int year);

    /**
     * 넣거나 갱신한다. <b>지우지 않는다.</b> 한 해를 통째로 갈아 끼우면 외부 출처가 빈 응답이나 부분
     * 응답을 준 날 시드까지 사라지고, 그 사이 사용자 달력에서 설날이 조용히 없어진다.
     *
     * @return 실제로 넣거나 갱신한 행 수
     */
    int upsertAll(HolidayCountry country, Collection<Holiday> holidays);
}
