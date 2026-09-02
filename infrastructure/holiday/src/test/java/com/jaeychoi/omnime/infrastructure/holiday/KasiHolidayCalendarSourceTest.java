package com.jaeychoi.omnime.infrastructure.holiday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.LocalDate;

import org.assertj.core.groups.Tuple;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.HolidayCountry;

/**
 * KASI와의 계약. 어떤 URL로 가는지, 이 제공자가 모양을 바꾸는 자리를 어떻게 읽는지, 그리고 실패했을 때
 * 무엇을 돌려주는지를 고정한다. 실제 호출은 하지 않는다 — 키가 없고, 있어도 테스트가 네트워크를 타면
 * 제공자가 흔들리는 날 우리 빌드가 함께 깨진다.
 */
class KasiHolidayCalendarSourceTest {

    private static final String BASE_URL = "https://apis.data.go.kr/B090041/openapi/service/SpcdeInfoService";
    private static final String SERVICE_KEY = "abc%2Bdef%3D";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final KasiHolidayCalendarSource source =
            new KasiHolidayCalendarSource(builder.build(), BASE_URL, SERVICE_KEY, 100);

    /**
     * 서비스 키가 <b>다시 인코딩되지 않고</b> 그대로 실려야 한다. 포털이 주는 Encoding 키에는 이미
     * {@code %2B}가 들어 있어, 한 번 더 인코딩되면 {@code %252B}가 되고 인증에서 거절당한다.
     * 문서에 있는 파라미터 다섯 개 말고는 아무것도 붙이지 않는다.
     */
    @Test
    void asksForTheWholeYearWithTheServiceKeyLeftAsItIs() {
        server.expect(requestTo(BASE_URL + "/getRestDeInfo?serviceKey=" + SERVICE_KEY
                        + "&solYear=2026&numOfRows=100&pageNo=1&_type=json"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        body(
                                """
                        [{"dateKind":"01","dateName":"개천절","isHoliday":"Y","locdate":20261003,"seq":1}]
                        """),
                        MediaType.APPLICATION_JSON));

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026))
                .containsExactly(new Holiday(LocalDate.of(2026, 10, 3), "개천절", false));

        server.verify();
    }

    /** 대체공휴일은 이름으로 알아본다. 이름이 시기마다 달라 정확히 일치로 보지 않는다. */
    @Test
    void marksBothSpellingsOfASubstituteHolidayAsSubstitute() {
        respondWith(
                """
                [{"dateName":"대체공휴일","isHoliday":"Y","locdate":20261005,"seq":1},
                 {"dateName":"대체휴무일","isHoliday":"Y","locdate":20180507,"seq":1},
                 {"dateName":"어린이날","isHoliday":"Y","locdate":20260505,"seq":1}]
                """);

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026))
                .extracting(Holiday::name, Holiday::substitute)
                .containsExactly(Tuple.tuple("대체공휴일", true), Tuple.tuple("대체휴무일", true), Tuple.tuple("어린이날", false));
    }

    /**
     * 같은 오퍼레이션이 쉬지 않는 기념일도 돌려준다. 그것까지 담으면 달력이 평일을 빨갛게 칠하고
     * 사용자가 출근을 빠뜨린다.
     */
    @Test
    void keepsOnlyTheDaysThatAreActuallyOff() {
        respondWith(
                """
                [{"dateName":"국군의 날","isHoliday":"N","locdate":20261001,"seq":1},
                 {"dateName":"개천절","isHoliday":"Y","locdate":20261003,"seq":1}]
                """);

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("개천절");
    }

    /** 결과가 하나인 해에는 {@code item}이 배열이 아니라 객체로 온다. 고정된 record면 그 해에만 깨진다. */
    @Test
    void readsASingleItemThatArrivesAsAnObjectInsteadOfAnArray() {
        server.expect(requestTo(Matchers.startsWith(BASE_URL)))
                .andRespond(withSuccess(
                        body(
                                """
                        {"dateName":"개천절","isHoliday":"Y","locdate":20261003,"seq":1}
                        """),
                        MediaType.APPLICATION_JSON));

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026))
                .extracting(Holiday::name)
                .containsExactly("개천절");
    }

    /** 결과가 없는 해에는 {@code items}가 객체가 아니라 빈 문자열로 온다. */
    @Test
    void readsAYearWithNoItemsAtAll() {
        server.expect(requestTo(Matchers.startsWith(BASE_URL)))
                .andRespond(withSuccess(
                        """
                        {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                         "body":{"items":"","numOfRows":100,"pageNo":1,"totalCount":0}}}
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026)).isEmpty();
    }

    /**
     * 제공자가 오류 코드를 200 본문으로 돌려주는 일이 있다. 헤더를 보지 않으면 그 응답이 "그 해에는
     * 공휴일이 없다"로 읽히고, 저장이 지우지 않는 upsert라 조용히 아무 일도 일어나지 않는다.
     */
    @Test
    void refusesABodyThatCarriesAnErrorResultCode() {
        server.expect(requestTo(Matchers.startsWith(BASE_URL)))
                .andRespond(withSuccess(
                        """
                        {"response":{"header":{"resultCode":"30","resultMsg":"SERVICE KEY IS NOT REGISTERED ERROR."},
                         "body":{}}}
                        """,
                        MediaType.APPLICATION_JSON));

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026)).isEmpty();
    }

    /**
     * 제공자가 죽어도 예외를 올리지 않는다. 이 호출자는 주기 작업이고, 여기서 던지면 공휴일 하나 때문에
     * 워커가 멈춘다 — 저장이 지우지 않으므로 빈 목록은 "이번 회차에 바뀐 것이 없다"와 같다.
     */
    @Test
    void answersAnEmptyListWhenTheProviderIsDown() {
        server.expect(requestTo(Matchers.startsWith(BASE_URL))).andRespond(withServerError());

        assertThat(source.holidaysOf(HolidayCountry.KR, 2026)).isEmpty();
    }

    private void respondWith(String items) {
        server.expect(requestTo(Matchers.startsWith(BASE_URL)))
                .andRespond(withSuccess(body(items), MediaType.APPLICATION_JSON));
    }

    /** 이 제공자의 공통 껍데기. 테스트마다 다른 것은 {@code item} 하나뿐이다. */
    private static String body(String items) {
        return """
                {"response":{"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."},
                 "body":{"items":{"item":%s},"numOfRows":100,"pageNo":1,"totalCount":1}}}
                """
                .formatted(items);
    }
}
