package com.jaeychoi.omnime.domain.holiday;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 어느 해를 물을지 정하는 정책. 여기서 지키는 것은 둘이다 — <b>확정된 해를 다시 묻지 않는 것</b>과,
 * <b>과거의 모름과 미래의 모름을 다르게 다루는 것.</b>
 *
 * <p>뒤의 것이 없으면 둘 중 하나가 된다. 모름을 전부 영구로 보면 KASI가 2029년을 여는 날 그것이 영영
 * 들어오지 않고, 전부 임시로 보면 백필이 매일 2001년부터 되짚는다.
 */
class BackfillHolidaysTest {

    private static final int THIS_YEAR = 2026;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-09-03T00:00:00Z"), ZoneOffset.UTC);

    private final InMemoryHolidayYearCoverageRepository coverage = new InMemoryHolidayYearCoverageRepository();
    private final RecordingSource source = new RecordingSource();
    private final InMemoryHolidayRepository holidays = new InMemoryHolidayRepository();

    private final BackfillHolidays backfill =
            new BackfillHolidays(new SyncHolidays(source, holidays, coverage, CLOCK), coverage, CLOCK);

    /** 첫 회차는 창 전체를 묻는다. 25년을 되짚고 5년을 내다본다. */
    @Test
    void asksAboutEveryYearInTheWindowOnItsFirstRun() {
        int asked = backfill.fill(HolidayCountry.KR);

        assertThat(asked).isEqualTo(31);
        assertThat(source.askedYears).startsWith(THIS_YEAR - 25).endsWith(THIS_YEAR + 5);
    }

    /** 확정된 해는 다시 묻지 않는다. 지난 공휴일은 바뀌지 않는다. */
    @Test
    void neverAsksAgainAboutAYearTheSourceAlreadyAnswered() {
        backfill.fill(HolidayCountry.KR);
        source.askedYears.clear();

        backfill.fill(HolidayCountry.KR);

        assertThat(source.askedYears).as("확정된 해는 빠지고 미래의 모름만 남는다").doesNotContain(THIS_YEAR - 10, THIS_YEAR);
    }

    /**
     * <b>과거의 모름은 한 번 적고 끝이다.</b> KASI는 2003년 이하를 영영 모르므로, 다시 물으면 매일
     * 같은 호출을 스무 번 넘게 버린다.
     */
    @Test
    void stopsAskingAboutPastYearsTheSourceSaidItDoesNotKnow() {
        source.unknownYears.add(THIS_YEAR - 25);
        backfill.fill(HolidayCountry.KR);
        source.askedYears.clear();

        backfill.fill(HolidayCountry.KR);

        assertThat(source.askedYears).doesNotContain(THIS_YEAR - 25);
    }

    /**
     * <b>미래의 모름은 뒤집힌다.</b> 출처는 해가 갈수록 앞을 늘려서, 지금 모른다고 한 2029년을 언젠가
     * 답한다. 그때 그것이 저절로 들어오려면 계속 물어야 한다.
     */
    @Test
    void keepsAskingAboutFutureYearsBecauseTheSourceWillEventuallyKnowThem() {
        source.unknownYears.add(THIS_YEAR + 3);
        backfill.fill(HolidayCountry.KR);
        source.askedYears.clear();

        backfill.fill(HolidayCountry.KR);

        assertThat(source.askedYears).contains(THIS_YEAR + 3);
    }

    /** 호출이 실패한 해는 기록이 남지 않으므로 다음 회차가 그대로 다시 집는다. */
    @Test
    void picksUpAgainOnAYearWhoseCallFailed() {
        source.failingYears.add(THIS_YEAR - 2);
        backfill.fill(HolidayCountry.KR);
        source.askedYears.clear();

        backfill.fill(HolidayCountry.KR);

        assertThat(source.askedYears).contains(THIS_YEAR - 2);
    }

    /** 출처가 통째로 꺼져 있으면 아무것도 확정되지 않고, 다음 회차가 창 전체를 그대로 다시 집는다. */
    private static final class RecordingSource implements HolidayCalendarSource {

        private final List<Integer> askedYears = new ArrayList<>();
        private final List<Integer> unknownYears = new ArrayList<>();
        private final List<Integer> failingYears = new ArrayList<>();

        @Override
        public HolidayLookup holidaysOf(HolidayCountry country, int year) {
            askedYears.add(year);
            if (failingYears.contains(year)) {
                return HolidayLookup.failed();
            }
            if (unknownYears.contains(year)) {
                return HolidayLookup.unknownYear();
            }
            return HolidayLookup.answered(List.of(new Holiday(LocalDate.of(year, 3, 1), "삼일절", false)));
        }
    }
}
