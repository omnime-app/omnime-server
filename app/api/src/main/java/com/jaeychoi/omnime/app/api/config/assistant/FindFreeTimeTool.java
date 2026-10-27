package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

import lombok.RequiredArgsConstructor;

/**
 * 빈 시간 찾기. 시간 칸 계산은 서버가 한다 — 모델이 일정 목록을 보고 빈 칸을 셈하면 틀린다. 흐린 때는 10-23에 정한 창을 쓴다
 * (저녁 18~22, 점심 11~14, 오전 9~12, 밤 21~24).
 */
@RequiredArgsConstructor
public final class FindFreeTimeTool implements AgentTool {
    static final int MAX_SLOTS = 40;
    private static final DateTimeFormatter SLOT = DateTimeFormatter.ofPattern("yyyy-MM-dd (E) HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter END = DateTimeFormatter.ofPattern("HH:mm");

    private static final ToolSpec SPEC = new ToolSpec(
            "find_free_time",
            "Find free time slots between two dates. Busy times come from the user's timed schedules.",
            List.of(
                    ToolParam.text("from", "first day, YYYY-MM-DD"),
                    ToolParam.text("to", "last day, YYYY-MM-DD"),
                    ToolParam.optionalText(
                            "part_of_day", "morning, lunch, evening, night, or HH:mm-HH:mm (default 09:00-22:00)"),
                    ToolParam.integer("minutes", "the shortest slot worth returning")),
            "빈 시간 찾는 중");

    private final ListScheduleOccurrences occurrences;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID userId = context.principal().userId();
        ZoneId zone = timezones.timezoneOf(userId);
        DayRange range = DayRange.of(input.requireText("from"), input.requireText("to"), zone);
        long minutes = input.integer("minutes").orElse(30L);
        if (minutes < 5 || minutes > 24 * 60) {
            throw ToolRejectedException.invalidInput("minutes must be between 5 and 1440");
        }
        FreeTime window = windowOf(input.text("part_of_day").orElse(""), Duration.ofMinutes(minutes));
        List<FreeTime.Busy> busy = occurrences.list(userId, range.startAt(), range.endAt(), zone).stream()
                .filter(occurrence ->
                        !occurrence.allDay() && occurrence.startAt() != null && occurrence.endAt() != null)
                .map(occurrence -> new FreeTime.Busy(
                        occurrence.startAt().atZoneSameInstant(zone),
                        occurrence.endAt().atZoneSameInstant(zone)))
                .toList();
        List<String> slots = window.within(range.from(), range.to(), zone, busy).stream()
                .limit(MAX_SLOTS)
                .map(slot -> slot.start().format(SLOT) + "-" + slot.end().format(END))
                .toList();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("free", slots);
        return new ToolOutput(List.of(), notes);
    }

    static FreeTime windowOf(String partOfDay, Duration minimum) {
        String value = partOfDay.strip().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "" -> new FreeTime(LocalTime.of(9, 0), LocalTime.of(22, 0), minimum);
            case "morning" -> new FreeTime(LocalTime.of(9, 0), LocalTime.of(12, 0), minimum);
            case "lunch" -> new FreeTime(LocalTime.of(11, 0), LocalTime.of(14, 0), minimum);
            case "evening" -> new FreeTime(LocalTime.of(18, 0), LocalTime.of(22, 0), minimum);
            case "night" -> new FreeTime(LocalTime.of(21, 0), LocalTime.MAX, minimum);
            default -> custom(value, minimum);
        };
    }

    private static FreeTime custom(String value, Duration minimum) {
        String[] parts = value.split("-");
        try {
            if (parts.length == 2) {
                LocalTime start = LocalTime.parse(parts[0].strip());
                LocalTime end = LocalTime.parse(parts[1].strip());
                if (end.isAfter(start)) {
                    return new FreeTime(start, end, minimum);
                }
            }
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput(
                    "part_of_day must be morning, lunch, evening, night, or HH:mm-HH:mm");
        }
        throw ToolRejectedException.invalidInput("part_of_day must be morning, lunch, evening, night, or HH:mm-HH:mm");
    }
}
