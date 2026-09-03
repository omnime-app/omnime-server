package com.jaeychoi.omnime.domain.holiday;

import java.time.Clock;
import java.time.Year;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 아직 물어보지 않은 해를 채운다. {@link SyncHolidays}가 한 해를 어떻게 반영할지 안다면, 이쪽은
 * <b>어느 해를 물을지</b>를 안다.
 *
 * <p>범위를 상수로 두고 출처의 실제 범위를 알아내지 않는 이유는 그것이 움직이기 때문이다. KASI는
 * 지금 2004~2028년을 답하고 2029년을 모르는데, 해가 가면 앞이 늘어난다. 창을 넉넉히 잡고 모르는 해를
 * 적어 두면, 범위를 어디에도 적지 않고도 저절로 따라간다.
 */
@Slf4j
@RequiredArgsConstructor
public class BackfillHolidays {

    /**
     * 되짚는 폭. 사용자가 달력을 20년 넘게 거슬러 올라가는 일은 드물지만, 한 해가 호출 하나고 한 번
     * 채우면 끝이라 아낄 것이 없다. KASI가 2004년부터 답하므로 이 창의 아래쪽 몇 해는 한 번 묻고
     * 모름으로 적힌다.
     */
    private static final int YEARS_BEHIND = 25;

    /**
     * 미리 보는 폭. 이 구간의 모름은 <b>영구적이지 않다</b> — 출처가 다음 해를 여는 날 뒤집힌다.
     * 그래서 여기만 다시 묻고, 그 비용은 하루에 호출 몇 개다.
     */
    private static final int YEARS_AHEAD = 5;

    private final SyncHolidays syncHolidays;
    private final HolidayYearCoverageRepository coverage;
    private final Clock clock;

    /** @return 이번 회차에 출처를 부른 횟수 */
    public int fill(HolidayCountry country) {
        int thisYear = Year.now(clock).getValue();
        int asked = 0;
        for (int year = thisYear - YEARS_BEHIND; year <= thisYear + YEARS_AHEAD; year++) {
            if (!shouldAsk(country, year, thisYear)) {
                continue;
            }
            syncHolidays.sync(country, year);
            asked++;
        }
        if (asked > 0) {
            log.info("holiday backfill asked the source about {} years for {}", asked, country);
        }
        return asked;
    }

    /**
     * 확정된 해는 다시 묻지 않는다 — 지난 공휴일은 바뀌지 않는다. 올해와 내년은 임시공휴일이 생기므로
     * 다시 물어야 하지만 그것은 갱신 작업의 몫이고, 여기서 함께 하면 두 작업이 같은 해를 두 번 부른다.
     *
     * <p><b>과거의 모름과 미래의 모름을 다르게 다룬다.</b> 2003년 이하는 출처가 영영 모르므로 한 번
     * 적고 끝이고, 2029년 이후는 출처가 앞을 늘리면 뒤집히므로 계속 묻는다. 과거를 다시 열어야 하면
     * 그 행을 지우는 것이 곧 다시 묻게 하는 방법이다.
     */
    private boolean shouldAsk(HolidayCountry country, int year, int thisYear) {
        return coverage.find(country, year)
                .map(known -> known.status() == HolidayCoverageStatus.UNAVAILABLE && year >= thisYear)
                .orElse(true);
    }
}
