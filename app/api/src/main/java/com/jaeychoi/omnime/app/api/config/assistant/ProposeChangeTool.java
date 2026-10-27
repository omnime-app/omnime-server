package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 고르고 난 일정을 바꾸자는 제안. 대상은 앞에서 받은 참조로만 가리킨다. 반영은 자동화 설정을 따르고, 새 이름·새 종류는 언제나 묻는다
 * (2026-10-28). 종류는 이름으로 받아 서버가 사용자의 종류에 맞춘다 — 못 맞추면 카드가 "‘이름’ 종류를 찾지 못했어요"라고 알린다.
 *
 * <p>반복 일정은 {@code occurrence_date}로 그 회차 하나를, {@code whole_series}로 전부를 가리킨다.
 */
@RequiredArgsConstructor
public final class ProposeChangeTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_update",
            "Propose changing a schedule found earlier. Give only what changes.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule to change"),
                    ToolParam.optionalText(
                            "occurrence_date", "for a repeating schedule, which day's occurrence (YYYY-MM-DD)"),
                    ToolParam.flag("whole_series", "true to change every occurrence of a repeating schedule"),
                    ToolParam.optionalText("new_title", "new title"),
                    ToolParam.optionalText("new_start", "new start, 2026-11-04T19:00"),
                    ToolParam.optionalText("new_end", "new end, 2026-11-04T20:00"),
                    ToolParam.optionalText("new_date", "move to this day, keeping the time (YYYY-MM-DD)"),
                    ToolParam.optionalText("new_time", "move to this time on the same day (HH:mm)"),
                    ToolParam.optionalText("new_location", "new place"),
                    ToolParam.optionalText("new_category", "move to the user's category with this name"),
                    ToolParam.optionalText("all_day", "true to make it all-day, false to give it a time"),
                    ToolParam.optionalText("repeat", "new repeat: NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: days as numbers 1=Mon .. 7=Sun"),
                    ToolParam.optionalText("repeat_until", "new last day of the repeat, 2026-12-24"),
                    ToolParam.integer("confidence", "0-100")),
            "변경 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ZoneId zone = desk.zoneOf(context);
        ObjectNode event =
                json.createObjectNode().put("action", "UPDATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode changes = event.putObject("changes");
        input.text("new_title").ifPresent(title -> changes.put("newTitle", title));
        input.text("new_start")
                .ifPresent(start -> changes.put(
                        "startAt", ProposalDesk.timeOf(start, zone, "new_start").toString()));
        input.text("new_end")
                .ifPresent(end -> changes.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "new_end").toString()));
        ProposalDesk.dayOf(input.text("new_date"), "new_date").ifPresent(day -> changes.put("date", day.toString()));
        input.text("new_time")
                .ifPresent(time -> changes.put("timeOfDay", timeOf(time).toString()));
        input.text("new_location").ifPresent(location -> changes.put("location", location));
        input.text("new_category").ifPresent(category -> changes.put("category", category));
        input.text("all_day").ifPresent(allDay -> changes.put("allDay", Boolean.parseBoolean(allDay.strip())));
        input.text("repeat").ifPresent(repeat -> changes.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), changes);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, changes);
        if (changes.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one thing to change");
        }
        return desk.propose(
                context,
                event,
                Optional.of(input.ref("schedule")),
                ProposalDesk.dayOf(input.text("occurrence_date"), "occurrence_date"),
                input.bool("whole_series").orElse(false));
    }

    private static LocalTime timeOf(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException wrong) {
            throw ToolRejectedException.invalidInput("new_time must look like 16:00");
        }
    }
}
