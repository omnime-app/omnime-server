package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;

import lombok.RequiredArgsConstructor;

/**
 * 분석한 일정 고치기 제안(EDIT). 고칠 수 없는 칸(함께 편집하는 사람의 종류, 가린 장소)과 이미 반복하는 일정의 주기는 버린다 — 분석 길
 * 규칙 그대로. 반복으로 바꾸기는 반복하지 않는 챌린지(매일·매주·매달)와 기념일(매년)만이다.
 */
@RequiredArgsConstructor
public final class SuggestEditTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "suggest_edit",
            "Suggest fixing the analyzed item itself (EDIT). Give only what changes.",
            List.of(
                    ToolParam.optionalText("new_title", "new title"),
                    ToolParam.optionalText("new_start", "2026-11-04T19:00"),
                    ToolParam.optionalText("new_end", "2026-11-04T20:00"),
                    ToolParam.flag("all_day", "true to make it all day"),
                    ToolParam.optionalText("new_location", "new place"),
                    ToolParam.optionalText("new_kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY or ITINERARY"),
                    ToolParam.optionalText("repeat", "DAILY, WEEKLY, MONTHLY or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: 1=Mon .. 7=Sun, as text"),
                    ToolParam.optionalText("repeat_until", "last day, 2026-12-31"),
                    ToolParam.integer("confidence", "0-100")),
            "고치기 제안 만드는 중");

    private final AnalysisDesk desk;
    private final UserTimezoneResolver timezones;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean proposes() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        ZoneId zone = timezones.timezoneOf(context.principal().userId());
        ObjectNode suggestion =
                json.createObjectNode().put("type", "EDIT").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode set = suggestion.putObject("set");
        input.text("new_title").ifPresent(title -> set.put("newTitle", title));
        input.text("new_start")
                .ifPresent(start -> set.put(
                        "startAt", ProposalDesk.timeOf(start, zone, "new_start").toString()));
        input.text("new_end")
                .ifPresent(end -> set.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "new_end").toString()));
        input.bool("all_day").ifPresent(allDay -> set.put("allDay", allDay));
        input.text("new_location").ifPresent(location -> set.put("location", location));
        input.text("new_kind").ifPresent(kind -> set.put("kind", kind));
        input.text("repeat").ifPresent(repeat -> set.put("recurrence", repeat));
        List<String> weekdays = input.texts("repeat_weekdays");
        if (!weekdays.isEmpty()) {
            var days = set.putArray("recurrenceWeekdays");
            for (String day : weekdays) {
                try {
                    days.add(Integer.parseInt(day.strip()));
                } catch (NumberFormatException wrong) {
                    throw ToolRejectedException.invalidInput("repeat_weekdays must be numbers 1-7");
                }
            }
        }
        ProposalDesk.dayOf(input.text("repeat_until"), "repeat_until")
                .ifPresent(day -> set.put("recurrenceEndAt", day.toString()));
        if (set.isEmpty()) {
            throw ToolRejectedException.invalidInput("say at least one thing to change");
        }
        return desk.suggest(context, suggestion);
    }
}
