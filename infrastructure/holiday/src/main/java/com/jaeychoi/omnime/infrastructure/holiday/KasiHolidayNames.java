package com.jaeychoi.omnime.infrastructure.holiday;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * 출처가 시기마다 다르게 부르는 이름을 하나로 모은다. <b>이 값은 달력에 그대로 찍힌다.</b>
 *
 * <p>2004~2028년 응답을 전부 받아 세어 보니 이름이 39종이었고, 같은 공휴일이 해에 따라 다른 이름으로
 * 왔다. 정규화하지 않으면 2015년 달력에 '신정', 2013년 달력에 '어린이 날'(출처의 띄어쓰기 오타),
 * 2018년 달력에 '대체휴무일'이 뜬다.
 *
 * <table>
 *   <caption>실측한 갈림</caption>
 *   <tr><td>신정 / 1월1일</td><td>2004~2017 / 2018~</td></tr>
 *   <tr><td>석가탄신일 / 부처님오신날</td><td>2004~2017 / 2018~</td></tr>
 *   <tr><td>대체공휴일 / 대체휴무일 / 대체공휴일(설날)</td><td>2014~ / 2018 / 2024~</td></tr>
 *   <tr><td>국회의원선거일 / 국회의원선거 / 제21대 국회의원선거</td><td>같은 선거의 세 표기</td></tr>
 * </table>
 *
 * <p>여기서 뜻을 지어내지 않는다. 모르는 이름은 그대로 통과시킨다 — 출처가 새 이름을 만들었을 때
 * 엉뚱한 이름으로 바꾸는 것보다 낯선 이름이 그대로 보이는 편이 낫고, 그래야 우리가 알아채고 고친다.
 */
final class KasiHolidayNames {

    /** {@code 대체공휴일(설날)}, {@code 임시공휴일(제21대 대통령 선거)}처럼 괄호로 사유를 덧붙인다. */
    private static final Pattern PARENTHETICAL = Pattern.compile("\\(.*\\)");

    /** {@code 제21대 국회의원선거}의 회차. 회차가 이름의 일부가 되면 같은 선거가 매번 새 이름이 된다. */
    private static final Pattern ORDINAL_PREFIX = Pattern.compile("^제\\d+대");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private static final Map<String, String> ALIASES = Map.of(
            "신정", "1월1일",
            "석가탄신일", "부처님오신날",
            "대체휴무일", "대체공휴일",
            "국회의원선거", "국회의원선거일",
            "대통령선거", "대통령선거일",
            "동시지방선거일", "전국동시지방선거일",
            "전국동시지방선거", "전국동시지방선거일");

    private KasiHolidayNames() {}

    static String normalize(String sourceName) {
        String stripped = WHITESPACE
                .matcher(PARENTHETICAL.matcher(sourceName).replaceAll(""))
                .replaceAll("");
        String withoutOrdinal = ORDINAL_PREFIX.matcher(stripped).replaceFirst("");
        String name = withoutOrdinal.isBlank() ? stripped : withoutOrdinal;
        return ALIASES.getOrDefault(name, name);
    }
}
