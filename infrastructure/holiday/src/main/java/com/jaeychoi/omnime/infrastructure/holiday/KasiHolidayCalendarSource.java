package com.jaeychoi.omnime.infrastructure.holiday;

import java.net.URI;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.databind.JsonNode;
import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCalendarSource;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 한국천문연구원(KASI) 특일 정보의 {@code getRestDeInfo}. 음력 기반 공휴일(설날·추석·부처님오신날)과
 * 그 해 국무회의로 정해지는 임시공휴일, 그리고 <b>대체공휴일</b>의 권위 있는 출처다.
 *
 * <p><b>대체공휴일을 우리가 계산하지 않는 이유.</b> 규칙 자체는 결정적이다 — 공휴일이 토·일 또는 다른
 * 공휴일과 겹치면 다음 첫 비공휴일 평일로 밀린다. 그런데 그 규칙의 <i>입력</i>이 결정적이지 않다.
 * 음력 공휴일과 임시공휴일을 모르는 상태로 겹침을 판정하면 틀린 날짜가 나온다. 2025년 어린이날은
 * 부처님오신날과 겹쳐 대체공휴일이 5월 6일이었는데, 양력 공휴일만 아는 계산은 그것을 알 수 없다.
 * 틀린 날짜는 빈 날짜보다 나쁘다 — 사용자 달력이 조용히 거짓말을 한다. 그래서 이 출처가 답한
 * 대체공휴일만 저장한다.
 *
 * <p>보내는 파라미터는 제공자 문서에 있는 것만이다({@code serviceKey}, {@code solYear},
 * {@code numOfRows}, {@code pageNo}, {@code _type}). {@code solMonth}는 선택이라 빼서 한 해를 통째로
 * 받는다.
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class KasiHolidayCalendarSource implements HolidayCalendarSource {

    private static final DateTimeFormatter LOCDATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    /** 정상 응답의 결과 코드. 이것이 아니면 본문이 비어 있거나 오류 설명이 들어 있다. */
    private static final String RESULT_CODE_OK = "00";

    /**
     * 대체공휴일을 알아보는 표지. 이름이 시기마다 달라서 정확히 일치로 보지 않는다 — 2018년에는
     * '대체휴무일'이었고 지금은 '대체공휴일'이다.
     */
    private static final String SUBSTITUTE_MARKER = "대체";

    private final RestClient http;
    private final String baseUrl;
    private final String serviceKey;
    private final int maxRows;

    /**
     * 실패해도 예외를 올리지 않고 빈 목록으로 답한다. 이 호출자는 주기 작업이고, 저장이 지우지 않는
     * upsert라 빈 응답은 "이번 회차에 바뀐 것이 없다"와 같다. 여기서 던지면 공휴일 하나 때문에 워커가
     * 멈춘다.
     */
    @Override
    public List<Holiday> holidaysOf(HolidayCountry country, int year) {
        if (country != HolidayCountry.KR) {
            // KASI는 대한민국 특일만 안다. 다른 나라를 물으면 없는 답을 지어내는 대신 비워 둔다.
            return List.of();
        }
        try {
            JsonNode response = http.get().uri(requestUri(year)).retrieve().body(JsonNode.class);
            return holidaysIn(response, year);
        } catch (RestClientException | IllegalArgumentException failure) {
            log.warn("KASI holiday lookup for {} failed: {}", year, failure.toString());
            return List.of();
        }
    }

    /**
     * URL을 직접 조립하고 {@link URI}로 넘긴다. {@code uri(String)}에 문자열을 주면 URI 템플릿으로
     * 보고 한 번 더 인코딩하는데, 공공데이터포털의 서비스 키는 이미 퍼센트 인코딩된 형태라 그때
     * {@code %}가 {@code %25}가 되어 인증이 깨진다.
     *
     * <p>그래서 설정에는 포털이 주는 두 값 중 <b>Encoding</b> 키를 넣는다. Decoding 키를 넣으면 그 안의
     * {@code +}가 질의 문자열에서 공백으로 읽혀 같은 자리에서 실패한다.
     */
    private URI requestUri(int year) {
        return URI.create(baseUrl + "/getRestDeInfo"
                + "?serviceKey=" + serviceKey
                + "&solYear=" + year
                + "&numOfRows=" + maxRows
                + "&pageNo=1"
                + "&_type=json");
    }

    /**
     * 응답을 {@code JsonNode}로 걷는다. record로 매핑하지 않는 이유는 이 제공자의 {@code items}가
     * 모양을 바꾸기 때문이다 — 결과가 없는 해에는 객체가 아니라 빈 문자열로 오고, 하나뿐인 해에는
     * 배열이 아니라 객체로 온다. 고정된 record는 그 두 해에만 깨지고, 깨지는 해는 미리 알 수 없다.
     */
    private List<Holiday> holidaysIn(JsonNode response, int year) {
        if (response == null) {
            return List.of();
        }
        String resultCode =
                response.path("response").path("header").path("resultCode").asText("");
        if (!RESULT_CODE_OK.equals(resultCode)) {
            log.warn("KASI holiday lookup for {} answered result code {}", year, resultCode);
            return List.of();
        }

        JsonNode items = response.path("response").path("body").path("items").path("item");
        List<Holiday> holidays = new ArrayList<>();
        for (JsonNode item : items.isArray() ? items : List.of(items)) {
            holidayIn(item).ifPresent(holidays::add);
        }
        return List.copyOf(holidays);
    }

    /**
     * 쉬는 날만 담는다. 같은 오퍼레이션이 국경일·기념일·절기도 돌려주는데 그중에는 쉬지 않는 날이
     * 섞여 있고({@code isHoliday=N}), 그것까지 달력에 빨갛게 칠하면 사용자가 출근을 빠뜨린다.
     */
    private Optional<Holiday> holidayIn(JsonNode item) {
        if (!item.isObject() || !"Y".equals(item.path("isHoliday").asText(""))) {
            return Optional.empty();
        }
        String name = item.path("dateName").asText("");
        String locdate = item.path("locdate").asText("");
        if (name.isBlank() || locdate.isBlank()) {
            return Optional.empty();
        }
        try {
            LocalDate date = LocalDate.parse(locdate, LOCDATE);
            return Optional.of(new Holiday(date, name, name.contains(SUBSTITUTE_MARKER)));
        } catch (DateTimeParseException malformed) {
            // 한 건이 이상하다고 그 해를 통째로 버리지 않는다. 나머지는 멀쩡하다.
            log.warn("KASI holiday item had an unreadable locdate; skipping it");
            return Optional.empty();
        }
    }
}
