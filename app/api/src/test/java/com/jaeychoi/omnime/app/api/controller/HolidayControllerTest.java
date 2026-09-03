package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayCoverageStatus;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayRule;
import com.jaeychoi.omnime.domain.holiday.HolidayRuleRepository;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverage;
import com.jaeychoi.omnime.domain.holiday.HolidayYearCoverageRepository;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;

/**
 * 공휴일 API의 HTTP 계약. iOS가 이 모양 그대로 파싱하므로 감싸는 키 이름과 {@code date}의 표기를
 * 여기서 고정한다 — 특히 {@code date}에 시각이나 오프셋이 붙으면 클라이언트에서 하루가 밀린다.
 *
 * <p>{@code coverage}도 함께 고정한다. 그것이 없으면 "출처가 확인해 준 해"와 "양력 고정까지만 아는
 * 해"와 "아예 모르는 해"가 모두 {@code 200} + 목록이라, 앱이 반쯤 채워진 달력을 완전한 것으로 그린다.
 */
class HolidayControllerTest {

    private static final int CONFIRMED_YEAR = 2026;

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HolidayController(new ListHolidays(
                    holidaysOf(
                            new Holiday(LocalDate.of(2026, 10, 3), "개천절", false),
                            new Holiday(LocalDate.of(2026, 10, 5), "대체공휴일", true)),
                    rulesOf(new HolidayRule("삼일절", 3, 1, 2004, null)),
                    coverageConfirmingOnly(CONFIRMED_YEAR))))
            .setControllerAdvice(new ApiExceptionHandler())
            // 날짜 표기가 이 테스트의 관심사라 컨버터를 기본값에 맡기지 않고 명시한다. 부트가 자동
            // 설정에서 꺼 주는 WRITE_DATES_AS_TIMESTAMPS를 여기서도 꺼야 운영과 같은 문자열이
            // 나온다 — 켜져 있으면 날짜가 "2026-10-03"이 아니라 [2026,10,3]으로 나간다.
            .setMessageConverters(new MappingJackson2HttpMessageConverter(Jackson2ObjectMapperBuilder.json()
                    .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                    .build()))
            .build();

    @Test
    void handsBackTheWholeYearUnderAHolidaysKey() throws Exception {
        mockMvc.perform(get("/v1/holidays").param("year", "2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.year").value(2026))
                .andExpect(jsonPath("$.coverage").value("CONFIRMED"))
                .andExpect(jsonPath("$.holidays.length()").value(2))
                .andExpect(jsonPath("$.holidays[0].date").value("2026-10-03"))
                .andExpect(jsonPath("$.holidays[0].name").value("개천절"))
                .andExpect(jsonPath("$.holidays[0].substitute").value(false))
                .andExpect(jsonPath("$.holidays[1].date").value("2026-10-05"))
                .andExpect(jsonPath("$.holidays[1].substitute").value(true));
    }

    /**
     * 출처가 확인하지 않은 해는 규칙으로 답하되 <b>부분이라고 말한다.</b> 목록만 보면 그럴듯하므로,
     * 앱이 이 값을 보고 설날 없는 달력을 완전한 것으로 그리지 않게 한다.
     */
    @Test
    void saysTheAnswerIsOnlyPartialForAYearTheSourceHasNotConfirmed() throws Exception {
        mockMvc.perform(get("/v1/holidays").param("year", "2031"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage").value("PARTIAL"))
                .andExpect(jsonPath("$.holidays.length()").value(1))
                .andExpect(jsonPath("$.holidays[0].date").value("2031-03-01"));
    }

    /** 규칙조차 모르는 해는 빈 목록이지만, 그 빈 목록이 무엇을 뜻하는지 함께 말한다. */
    @Test
    void admitsWhenItKnowsNothingAboutTheYear() throws Exception {
        mockMvc.perform(get("/v1/holidays").param("year", "1950"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coverage").value("UNKNOWN"))
                .andExpect(jsonPath("$.holidays").isEmpty());
    }

    /** 범위 밖의 연도는 빈 200이 아니라 400이다. 오타와 "그 해에는 공휴일이 없다"를 나눠야 한다. */
    @Test
    void refusesAYearOutsideTheCalendarRange() throws Exception {
        mockMvc.perform(get("/v1/holidays").param("year", "0")).andExpect(status().isBadRequest());
    }

    /** {@code year}는 필수다. 기본값을 주면 클라이언트가 빠뜨린 것을 서버가 대신 골라 준 것이 된다. */
    @Test
    void refusesARequestWithoutAYear() throws Exception {
        mockMvc.perform(get("/v1/holidays")).andExpect(status().isBadRequest());
    }

    private static HolidayRuleRepository rulesOf(HolidayRule... rules) {
        return country -> List.of(rules);
    }

    private static HolidayYearCoverageRepository coverageConfirmingOnly(int year) {
        return new HolidayYearCoverageRepository() {

            @Override
            public Optional<HolidayYearCoverage> find(HolidayCountry country, int asked) {
                return asked == year
                        ? Optional.of(new HolidayYearCoverage(
                                asked, HolidayCoverageStatus.CONFIRMED, Instant.parse("2026-09-03T00:00:00Z")))
                        : Optional.empty();
            }

            @Override
            public void record(HolidayCountry country, int asked, HolidayCoverageStatus status, Instant askedAt) {
                throw new UnsupportedOperationException("The read API never writes");
            }
        };
    }

    private static HolidayRepository holidaysOf(Holiday... holidays) {
        return new HolidayRepository() {

            @Override
            public List<Holiday> findByCountryAndYear(HolidayCountry country, int year) {
                return List.of(holidays);
            }

            @Override
            public int upsertAll(HolidayCountry country, Collection<Holiday> incoming) {
                throw new UnsupportedOperationException("The read API never writes");
            }
        };
    }
}
