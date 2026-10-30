package com.jaeychoi.omnime.app.api.config.assistant.roster;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.TurnDevice;

/**
 * 근무 보기의 기간 말("이번 주", "다음 주", "이번 달", "다음 달", "지난달")을 날짜 둘로 — 정해진 산수라 모델이 하지 않는다(실측 10-31: "다음 주 내 근무"에
 * 모델이 기간을 비워 오늘부터 일주일만 셌다). 주는 앱의 주 시작 요일(이번 턴의 기기 문맥, 없으면 월요일)부터 7일이고, 오늘은 그 사람의 시간대로 센다 —
 * 앱 달력의 "이번 주"와 같은 칸이다.
 */
public record RosterPeriod(LocalDate from, LocalDate to) {
    /** 앱이 기기 문맥을 싣지 않았을 때의 주 시작 — 앱의 기본값. */
    static final DayOfWeek DEFAULT_WEEK_START = DayOfWeek.MONDAY;

    static final ToolParam PARAM = ToolParam.optionalText(
            "period",
            "THIS_WEEK, NEXT_WEEK, LAST_WEEK, THIS_MONTH, NEXT_MONTH or LAST_MONTH for 이번 주, 다음 주, 지난주, 이번 달,"
                    + " 다음 달, 지난달; the server works out the days (then leave from/to out)");

    /** 말한 기간 — 없으면 비어 있다. 모르는 값은 모델의 잘못이라 막는다. */
    static Optional<RosterPeriod> of(ToolInput input, ToolContext context, LocalDate today) {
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
        LocalDate week = today.with(TemporalAdjusters.previousOrSame(weekStart));
        LocalDate month = today.withDayOfMonth(1);
        return switch (period.strip().toUpperCase(Locale.ROOT)) {
            case "THIS_WEEK" -> new RosterPeriod(week, week.plusDays(6));
            case "NEXT_WEEK" -> new RosterPeriod(
                    week.plusWeeks(1), week.plusWeeks(1).plusDays(6));
            case "LAST_WEEK" -> new RosterPeriod(week.minusWeeks(1), week.minusDays(1));
            case "THIS_MONTH" -> new RosterPeriod(month, month.with(TemporalAdjusters.lastDayOfMonth()));
            case "NEXT_MONTH" -> new RosterPeriod(
                    month.plusMonths(1), month.plusMonths(1).with(TemporalAdjusters.lastDayOfMonth()));
            case "LAST_MONTH" -> new RosterPeriod(month.minusMonths(1), month.minusDays(1));
            default -> throw ToolRejectedException.invalidInput(
                    "period is THIS_WEEK, NEXT_WEEK, LAST_WEEK, THIS_MONTH, NEXT_MONTH or LAST_MONTH");
        };
    }
}
