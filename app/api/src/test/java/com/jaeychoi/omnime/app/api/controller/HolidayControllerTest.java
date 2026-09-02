package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.fasterxml.jackson.databind.SerializationFeature;
import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;
import com.jaeychoi.omnime.domain.holiday.HolidayRepository;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;

/**
 * 공휴일 API의 HTTP 계약. iOS가 이 모양 그대로 파싱하므로 감싸는 키 이름과 {@code date}의 표기를
 * 여기서 고정한다 — 특히 {@code date}에 시각이나 오프셋이 붙으면 클라이언트에서 하루가 밀린다.
 */
class HolidayControllerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new HolidayController(new ListHolidays(holidaysOf(
                    new Holiday(LocalDate.of(2026, 10, 3), "개천절", false),
                    new Holiday(LocalDate.of(2026, 10, 5), "대체공휴일", true)))))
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
                .andExpect(jsonPath("$.holidays.length()").value(2))
                .andExpect(jsonPath("$.holidays[0].date").value("2026-10-03"))
                .andExpect(jsonPath("$.holidays[0].name").value("개천절"))
                .andExpect(jsonPath("$.holidays[0].substitute").value(false))
                .andExpect(jsonPath("$.holidays[1].date").value("2026-10-05"))
                .andExpect(jsonPath("$.holidays[1].substitute").value(true));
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
