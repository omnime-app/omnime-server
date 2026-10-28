package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.holiday.Holiday;
import com.jaeychoi.omnime.domain.holiday.ListHolidays;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;

import lombok.RequiredArgsConstructor;

/** 공휴일. 누구의 데이터도 아니라 참조 없이 덧말로만 준다. */
@RequiredArgsConstructor
public final class ListHolidaysTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "list_holidays",
            "List public holidays between two dates.",
            List.of(ToolParam.text("from", "first day, YYYY-MM-DD"), ToolParam.text("to", "last day, YYYY-MM-DD")),
            "공휴일 보는 중");

    private final ListHolidays listHolidays;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        DayRange range = DayRange.of(input.requireText("from"), input.requireText("to"), zone);
        List<String> found = new ArrayList<>();
        for (int year = range.from().getYear(); year <= range.to().getYear(); year++) {
            for (Holiday holiday : listHolidays.of(year).holidays()) {
                if (!holiday.date().isBefore(range.from()) && !holiday.date().isAfter(range.to())) {
                    found.add(holiday.date() + " " + holiday.name());
                }
            }
        }
        return new ToolOutput(List.of(), Map.of("holidays", found));
    }
}
