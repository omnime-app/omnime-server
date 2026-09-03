package com.jaeychoi.omnime.domain.holiday;

import java.util.List;

/**
 * 바깥 출처에 한 해를 물어본 결과.
 *
 * <p>예전에는 {@code List<Holiday>} 하나였고 실패도 빈 목록이었다. 그래서 <b>출처가 그 해를 모르는
 * 것과 호출이 실패한 것이 구별되지 않았고</b>, 그 둘을 가르지 못하면 커버리지를 적을 수 없다 —
 * 모르는 해는 적어 두고 그만 물어야 하지만, 실패한 해는 적지 말고 다시 물어야 한다.
 */
public record HolidayLookup(Status status, List<Holiday> holidays) {

    public enum Status {
        /** 출처가 그 해를 답했다. */
        ANSWERED,
        /** 정상 응답인데 그 해에 아는 것이 없다. KASI는 2004년 이전과 2029년 이후가 그렇다. */
        UNKNOWN_YEAR,
        /** 부르지 못했거나 오류 코드가 왔다. 다시 물어야 한다. */
        FAILED
    }

    public HolidayLookup {
        holidays = List.copyOf(holidays);
    }

    public static HolidayLookup answered(List<Holiday> holidays) {
        return holidays.isEmpty() ? unknownYear() : new HolidayLookup(Status.ANSWERED, holidays);
    }

    public static HolidayLookup unknownYear() {
        return new HolidayLookup(Status.UNKNOWN_YEAR, List.of());
    }

    public static HolidayLookup failed() {
        return new HolidayLookup(Status.FAILED, List.of());
    }
}
