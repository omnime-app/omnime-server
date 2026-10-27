package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/** 새 일정 제안. 자동화 설정에 따라 바로 들어가거나 AI Inbox에서 확인을 기다린다. */
@RequiredArgsConstructor
public final class ProposeCreateTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_create",
            "Propose a new schedule. It may be added at once or wait for the user's confirmation, by the user's settings.",
            List.of(
                    ToolParam.text("title", "short title"),
                    ToolParam.text("start", "2026-11-04T19:00, or 2026-11-04 for an all-day schedule"),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.optionalText("notes", "a short note on the schedule, e.g. which round falls when"),
                    ToolParam.optionalText("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY, or ITINERARY (default PLAIN)"),
                    ToolParam.optionalText("repeat", "NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: days as numbers 1=Mon .. 7=Sun"),
                    ToolParam.optionalText("repeat_until", "last day of the repeat, 2026-12-24"),
                    ToolParam.texts("steps", "sub-tasks for a TODO"),
                    ToolParam.optionalInteger("since_year", "ANNIVERSARY only: the year it began, if said"),
                    ToolParam.texts(
                            "stops",
                            "ITINERARY only: each stop as day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; "
                                    + "leave unknown parts empty"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "일정 제안 만드는 중");

    private final ProposalDesk desk;
    private final ObjectMapper json;
    /** 새 여정 하나의 코스 수. 넘으면 앞의 것만 두고 잘렸다고 적는다 — 해석 길과 같은 상한이다. */
    private final int maxCourseStops;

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
        ZoneId zone = desk.zoneOf(context);
        String start = input.requireText("start");
        ObjectNode event =
                json.createObjectNode().put("action", "CREATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode schedule = event.putObject("schedule");
        schedule.put("title", input.requireText("title"));
        schedule.put("startAt", ProposalDesk.timeOf(start, zone, "start").toString());
        input.text("end")
                .ifPresent(end -> schedule.put(
                        "endAt", ProposalDesk.timeOf(end, zone, "end").toString()));
        schedule.put("allDay", start.length() <= 10);
        input.text("location").ifPresent(location -> schedule.put("location", location));
        input.text("notes").ifPresent(notes -> schedule.put("description", notes));
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        // 여정은 날 단위다 — 시각은 코스의 줄이 갖는다(해석 길과 같다).
        if (input.text("kind").filter("ITINERARY"::equalsIgnoreCase).isPresent()) {
            schedule.put("allDay", true);
        }
        input.text("repeat").ifPresent(repeat -> schedule.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), schedule);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, schedule);
        input.integer("since_year").ifPresent(year -> schedule.put("anniversarySinceYear", year));
        ProposalDesk.putCourseStops(input.texts("stops"), maxCourseStops, schedule);
        List<String> steps = input.texts("steps");
        if (!steps.isEmpty()) {
            steps.forEach(schedule.putArray("steps")::add);
        }
        return desk.propose(context, event, Optional.empty(), Optional.empty(), false);
    }
}
