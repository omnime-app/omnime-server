package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayCoverageStatus;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverage;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.schedule.model.ImportedScheduleContent;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 기간 안의 공휴일과 가져온 일정을 모으는 어댑터. 이름을 맞대는 규칙은 BlockedMatchTest가 본다. */
class CalendarBlockedTargetLookupTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final OffsetDateTime DAY = OffsetDateTime.parse("2026-10-03T00:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();

    private final CalendarBlockedTargetLookup lookup =
            new CalendarBlockedTargetLookup(holidays(), schedules, providers());

    @Test
    void findsTheHolidayOnTheStatedDayOnly() {
        List<BlockedMatch> found = lookup.within(USER_ID, DAY, DAY.plusDays(1));

        assertThat(found).containsExactly(BlockedMatch.holiday("개천절"));
    }

    @Test
    void doesNotCountTheDayTheRangeEndsAt() {
        List<BlockedMatch> found = lookup.within(USER_ID, DAY.minusDays(1), DAY);

        assertThat(found).isEmpty();
    }

    @Test
    void namesTheProviderOfAnImportedSchedule() {
        schedules.save(Schedule.imported(
                USER_ID,
                new ImportedScheduleContent(
                        "강남 헤어살롱", null, DAY.plusHours(14), DAY.plusHours(15), false, "Asia/Seoul", null),
                new ScheduleOrigin("naver-booking", "calendar-url", "네이버 예약", "event-1")));
        schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "내가 만든 일정",
                        null,
                        DAY.plusHours(9),
                        DAY.plusHours(10),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of())));

        List<BlockedMatch> found = lookup.within(USER_ID, DAY, DAY.plusDays(1));

        assertThat(found).containsExactly(BlockedMatch.holiday("개천절"), BlockedMatch.imported("강남 헤어살롱", "네이버 예약"));
    }

    @Test
    void returnsNothingForAnEmptyRange() {
        assertThat(lookup.within(USER_ID, DAY, DAY)).isEmpty();
    }

    private static ListHolidays holidays() {
        HolidayRepository repository = new HolidayRepository() {
            @Override
            public List<Holiday> findByCountryAndYear(HolidayCountry country, int year) {
                return year == 2026
                        ? List.of(
                                new Holiday(LocalDate.of(2026, 10, 3), "개천절", false),
                                new Holiday(LocalDate.of(2026, 10, 9), "한글날", false))
                        : List.of();
            }

            @Override
            public int upsertAll(HolidayCountry country, Collection<Holiday> holidays) {
                return 0;
            }
        };
        HolidayYearCoverageRepository coverage = new HolidayYearCoverageRepository() {
            @Override
            public Optional<HolidayYearCoverage> find(HolidayCountry country, int year) {
                return Optional.of(new HolidayYearCoverage(year, HolidayCoverageStatus.CONFIRMED, Instant.EPOCH));
            }

            @Override
            public void record(HolidayCountry country, int year, HolidayCoverageStatus status, Instant askedAt) {}
        };
        return new ListHolidays(repository, country -> List.of(), coverage);
    }

    private static IntegrationProviderRepository providers() {
        IntegrationProvider naver = new IntegrationProvider(
                "naver-booking", IntegrationProviderKind.CALENDAR, "네이버 예약", null, true, null, null, 0);
        return new IntegrationProviderRepository() {
            @Override
            public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
                return List.of(naver);
            }

            @Override
            public Optional<IntegrationProvider> findByKey(String key) {
                return naver.key().equals(key) ? Optional.of(naver) : Optional.empty();
            }
        };
    }
}
