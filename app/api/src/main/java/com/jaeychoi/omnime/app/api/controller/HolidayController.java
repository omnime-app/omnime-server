package com.jaeychoi.omnime.app.api.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.HolidayApiSpec;
import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCalendar;
import com.jaeychoi.omnime.domain.holiday.HolidayCoverage;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;

import lombok.RequiredArgsConstructor;

/**
 * 읽기 전용이다. 공휴일은 사용자가 만들지도 고치지도 지우지도 못하는 불변 데이터라 쓰기 엔드포인트가
 * 없다 — 표를 채우는 것은 {@code HolidaySyncWorker}뿐이다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/holidays")
public class HolidayController implements HolidayApiSpec {

    private final ListHolidays listHolidays;

    /**
     * 한 해를 통째로 준다. 달마다 부르지 않는 이유는 한 해가 몇십 건이라 통째로 캐시하는 편이 싸고,
     * 달로 자르면 연말 대체공휴일이 해를 넘어간 해에 클라이언트가 두 번 불러야 하기 때문이다.
     *
     * <p>연도 범위 검사는 도메인이 한다. 여기서 다시 막으면 오류 본문이 두 갈래가 된다.
     */
    @Override
    @GetMapping
    public HolidaysResponse list(@RequestParam int year) {
        return HolidaysResponse.from(listHolidays.of(year));
    }

    /**
     * {@code coverage}가 <b>목록만큼 중요하다.</b> 이것이 없으면 "출처가 확인해 준 완전한 해"와
     * "양력 고정까지만 아는 해"와 "아예 모르는 해"가 모두 {@code 200} + 목록이라, 앱이 반쯤 채워진
     * 달력을 완전한 것으로 그린다.
     */
    public record HolidaysResponse(int year, HolidayCoverage coverage, List<HolidayResponse> holidays) {

        static HolidaysResponse from(HolidayCalendar calendar) {
            return new HolidaysResponse(
                    calendar.year(),
                    calendar.coverage(),
                    calendar.holidays().stream().map(HolidayResponse::from).toList());
        }
    }

    /**
     * {@code date}는 시각도 타임존도 없는 {@code YYYY-MM-DD}다. 공휴일은 날짜지 순간이 아니라서,
     * 시각을 실으면 클라이언트의 시간대에 따라 하루가 밀려 그려진다.
     */
    public record HolidayResponse(LocalDate date, String name, boolean substitute) {

        static HolidayResponse from(Holiday holiday) {
            return new HolidayResponse(holiday.date(), holiday.name(), holiday.substitute());
        }
    }
}
