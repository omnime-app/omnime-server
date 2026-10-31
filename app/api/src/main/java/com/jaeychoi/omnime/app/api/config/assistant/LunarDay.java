package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 사람이 말한 음력 날("음력 3월 3일"). 달력에는 음력 반복이 없어 지시문의 규칙은 정해져 있다 — 바꾸지 않고 적힌 달·날 그대로 두고, 메모에 "음력 M월
 * D일"을 적고, 생일·기념일이면 해마다 도는 기념일이다({@code shared/schedule-kinds.txt}). 정해진 규칙이라 코드가 맞춘다(실측 10-31: 모델이 양력으로
 * 바꿔 4월 9일 보통 일정으로 냈다).
 */
record LunarDay(MonthDay day) {
    private static final Pattern SAID = Pattern.compile("음력\\s*([0-9]{1,2})\\s*월\\s*([0-9]{1,2})\\s*일");
    /** 해마다 돌아오는 날 — 생일·기일·기념일. */
    private static final Pattern YEARLY = Pattern.compile("생일|생신|기일|제사|기념일");
    /** 그날의 모임 — "생신 식사"는 그 시각의 보통 일정이다. */
    private static final Pattern GATHERING = Pattern.compile("식사|파티|모임|저녁|점심|아침|잔치");

    static Optional<LunarDay> in(String said) {
        Matcher found = SAID.matcher(said);
        if (!found.find()) {
            return Optional.empty();
        }
        try {
            return Optional.of(
                    new LunarDay(MonthDay.of(Integer.parseInt(found.group(1)), Integer.parseInt(found.group(2)))));
        } catch (DateTimeException notADay) {
            return Optional.empty();
        }
    }

    /** 생일·기념일 같은 해마다 도는 날이고 그날의 모임이 아니다. */
    static boolean yearly(String said) {
        return YEARLY.matcher(said).find() && !GATHERING.matcher(said).find();
    }

    /** 오늘부터 처음 오는 그 달·날(적힌 그대로, 바꾸지 않는다). 2월 29일은 윤년에만 있으니 그해가 아니면 28일이다. */
    LocalDate nextFrom(LocalDate today) {
        LocalDate thisYear = day.atYear(today.getYear());
        return thisYear.isBefore(today) ? day.atYear(today.getYear() + 1) : thisYear;
    }

    String note() {
        return "음력 " + day.getMonthValue() + "월 " + day.getDayOfMonth() + "일";
    }
}
