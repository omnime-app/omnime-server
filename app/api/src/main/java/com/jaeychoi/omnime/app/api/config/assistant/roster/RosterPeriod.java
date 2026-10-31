package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;

/**
 * 근무 보기의 기간 말("이번 주", "다음 주", "이번 달", "다음 달", "지난달")을 날짜 둘로 — 정해진 산수라 모델이 하지 않는다(실측 10-31: "다음 주 내 근무"에
 * 모델이 기간을 비워 오늘부터 일주일만 셌다). 주는 앱의 주 시작 요일(이번 턴의 기기 문맥, 없으면 월요일)부터 7일이고, 오늘은 그 사람의 시간대로 센다 —
 * 앱 달력의 "이번 주"와 같은 칸이다.
 *
 * <p>이름 붙은 달("11월")은 {@code 2026-11}로 받아 그 달 1일~말일로 편다 — "지난달·다음 달"로 옮기는 셈을 모델이 하지 않게(실측 10-31: 10월
 * 31일에 "11월에 나 몇 번 일해?"를 LAST_MONTH로 보냈다).
 */
public record RosterPeriod(LocalDate from, LocalDate to) {
    /** 앱이 기기 문맥을 싣지 않았을 때의 주 시작 — 앱의 기본값. */
    static final DayOfWeek DEFAULT_WEEK_START = DayOfWeek.MONDAY;

    /** 이름 붙은 달 — "2026-11". */
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-[0-9]{2}");

    public static final ToolParam PARAM = ToolParam.optionalText(
            "period",
            "THIS_WEEK, NEXT_WEEK, LAST_WEEK, THIS_MONTH, NEXT_MONTH or LAST_MONTH for 이번 주, 다음 주, 지난주, 이번 달,"
                    + " 다음 달, 지난달; a named month as YYYY-MM (11월 -> 2026-11); the server works out the days"
                    + " (then leave from/to out)");

    /** 사람이 기간을 말한 자리 — "이번 주"(주말은 아니다), "다음 달", "11월", "10일", "어제". */
    private static final Pattern STATED = Pattern.compile(
            "(이번|다음|지난|저번|다다음)\\s*(주(?!말)|달)|담주|[0-9]{1,2}\\s*월|[0-9]{1,2}\\s*일(?!요)|지난달|저번달|다음달|이번달|어제|오늘|내일|모레");

    /**
     * 이번 턴의 말에 기간이 없다 — 모델이 지어 넣은 기간이다. 그 기간에 근무표가 없으면 지금 근무표로 본다(실측 10-31: "이번 근무표 주말 근무 몇
     * 번?"에 모델이 THIS_MONTH를 넣어 10월을 찾고, 11월 2일에 시작하는 근무표를 두고 "찾지 못했어요"라고 했다).
     */
    static boolean notStatedIn(String turnText) {
        return !STATED.matcher(turnText).find();
    }

    /** 말한 기간 — 없으면 비어 있다. 모르는 값은 모델의 잘못이라 막는다. */
    public static Optional<RosterPeriod> of(ToolInput input, ToolContext context, LocalDate today) {
        Optional<String> said = input.text("period").filter(text -> !text.isBlank());
        if (said.isEmpty()) {
            return Optional.empty();
        }
        DayOfWeek weekStart = context.device()
                .flatMap(TurnDevice::settings)
                .map(TurnDevice.Settings::weekStart)
                .orElse(DEFAULT_WEEK_START);
        return Optional.of(of(said.get(), today, weekStart));
    }

    static RosterPeriod of(String period, LocalDate today, DayOfWeek weekStart) {
        String said = period.strip().toUpperCase(Locale.ROOT);
        if (MONTH.matcher(said).matches()) {
            try {
                YearMonth month = YearMonth.parse(said);
                return new RosterPeriod(month.atDay(1), month.atEndOfMonth());
            } catch (DateTimeException invalid) {
                throw ToolRejectedException.invalidInput("a month is YYYY-MM");
            }
        }
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(weekStart));
        LocalDate month = today.withDayOfMonth(1);
        return switch (said) {
            case "THIS_WEEK" -> new RosterPeriod(week, week.plusDays(6));
            case "NEXT_WEEK" -> new RosterPeriod(
                    week.plusWeeks(1), week.plusWeeks(1).plusDays(6));
            case "LAST_WEEK" -> new RosterPeriod(week.minusWeeks(1), week.minusDays(1));
            case "THIS_MONTH" -> new RosterPeriod(month, month.with(TemporalAdjusters.lastDayOfMonth()));
            case "NEXT_MONTH" -> new RosterPeriod(
                    month.plusMonths(1), month.plusMonths(1).with(TemporalAdjusters.lastDayOfMonth()));
            case "LAST_MONTH" -> new RosterPeriod(month.minusMonths(1), month.minusDays(1));
            default -> throw ToolRejectedException.invalidInput(
                    "period is THIS_WEEK, NEXT_WEEK, LAST_WEEK, THIS_MONTH, NEXT_MONTH, LAST_MONTH or YYYY-MM");
        };
    }
}
