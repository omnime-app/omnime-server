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
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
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
        List<String> weekdays = input.texts("repeat_weekdays");
        if (!weekdays.isEmpty()) {
            var days = schedule.putArray("recurrenceWeekdays");
            for (String day : weekdays) {
                try {
                    days.add(Integer.parseInt(day.strip()));
                } catch (NumberFormatException wrong) {
                    throw ToolRejectedException.invalidInput("repeat_weekdays must be numbers 1-7");
                }
            }
        }
        // 끝나는 날은 그날 끝까지(그 사람의 시간대) — 그날의 회차가 든다.
        ProposalDesk.dayOf(input.text("repeat_until"), "repeat_until")
                .ifPresent(day -> schedule.put(
                        "recurrenceEndAt",
                        day.atTime(23, 59).atZone(zone).toOffsetDateTime().toString()));
        input.integer("since_year").ifPresent(year -> schedule.put("anniversarySinceYear", year));
        courseStops(input.texts("stops"), schedule);
        List<String> steps = input.texts("steps");
        if (!steps.isEmpty()) {
            steps.forEach(schedule.putArray("steps")::add);
        }
        return desk.propose(context, event, Optional.empty(), Optional.empty(), false);
    }

    /** 코스 줄을 해석 길의 모양({@code courseStops})으로. 이름이 없으면 장소를 이름으로 쓰고, 둘 다 없는 줄은 버린다. */
    private void courseStops(List<String> lines, ObjectNode schedule) {
        if (lines.isEmpty()) {
            return;
        }
        var stops = schedule.putArray("courseStops");
        for (String line : lines) {
            String[] parts = line.split("\\|", -1);
            if (parts.length != 4) {
                throw ToolRejectedException.invalidInput("each stop must look like day|time|name|place");
            }
            String title = parts[2].isBlank() ? parts[3].strip() : parts[2].strip();
            if (title.isEmpty()) {
                continue;
            }
            if (stops.size() == maxCourseStops) {
                schedule.put("courseTruncated", true);
                break;
            }
            ObjectNode stop = stops.addObject().put("title", title);
            if (!parts[0].isBlank()) {
                stop.put("day", parts[0].strip());
            }
            if (!parts[1].isBlank()) {
                stop.put("time", parts[1].strip());
            }
            if (!parts[3].isBlank()) {
                stop.put("location", parts[3].strip());
            }
        }
    }
}
