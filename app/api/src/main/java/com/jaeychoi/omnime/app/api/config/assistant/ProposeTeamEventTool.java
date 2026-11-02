package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeams;
import com.jaeychoi.omnime.domain.interpretation.job.AvailableTeams;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정 제안 — {@code @}모임 요청과 같은 카드가 된다. 멤버에게 알림이 가므로 언제나 사람이 [보내기]를 누른다. 함께할 사람은 이름으로
 * 받고 멤버에 맞추는 일은 서버가 한다. 모임은 보이는 것({@link AssistantVisibility})에 더해 지금 모임 일정을 만들 수 있어야 한다(멤버이고
 * 진행 중).
 */
@RequiredArgsConstructor
public final class ProposeTeamEventTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "propose_team_event",
            "Propose a new schedule in one of the user's groups. The user reviews it and sends it to the members.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.text("title", "short title"),
                    ToolParam.text("start", ProposeCreateTool.START),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.optionalText("notes", "a short note on the schedule, e.g. what to bring"),
                    ToolParam.optionalText("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY, or ITINERARY (default PLAIN)"),
                    ToolParam.optionalText("repeat", "NONE, DAILY, WEEKLY, MONTHLY, or YEARLY"),
                    ToolParam.texts("repeat_weekdays", "WEEKLY only: days as numbers 1=Mon .. 7=Sun"),
                    ToolParam.optionalText("repeat_until", "last day of the repeat, 2026-12-24"),
                    ToolParam.optionalInteger("since_year", "ANNIVERSARY only: the year it began, if said"),
                    ToolParam.texts(
                            "stops",
                            "ITINERARY only: each stop as day|time|name|place, e.g. 2026-11-07|12:30|돼지국밥|서면; "
                                    + "leave unknown parts empty"),
                    ToolParam.texts("with", "member names to invite; empty means every member"),
                    ToolParam.flag(
                            "apply",
                            "false only if the user said others may not ask to join (default true, as in the app)"),
                    ToolParam.flag("editable", "participants may edit the schedule"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "모임 일정 제안 만드는 중");

    private final ProposalDesk desk;
    private final AvailableTeams availableTeams;
    private final ObjectMapper json;
    /** 새 여정 하나의 코스 수 — 개인 일정 제안({@link ProposeCreateTool})과 같은 상한이다. */
    private final int maxCourseStops;

    private final Clock clock;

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
        UUID team = input.ref("team");
        List<UUID> available = availableTeams.of(context.principal().userId(), List.of(team));
        if (available.isEmpty()) {
            return ToolOutput.note("not_proposed", "GROUP_NOT_ACTIVE");
        }
        ZoneId zone = desk.zoneOf(context);
        String start = input.requireText("start");
        // 음력 날은 모델이 말한 그대로 적고 양력 날은 서버가 찾는다 — 개인 일정 제안과 같다(ProposeCreateTool).
        Optional<LunarDay.Written> written = LunarDay.written(start, "start");
        Optional<LunarDay.Start> lunar =
                written.map(day -> day.startFrom(LocalDate.now(clock.withZone(zone)), "start"));
        ObjectNode event =
                json.createObjectNode().put("action", "CREATE").put("confidence", ProposalDesk.confidenceOf(input));
        ObjectNode schedule = event.putObject("schedule");
        schedule.put("title", input.requireText("title"));
        OffsetDateTime startAt = lunar.isPresent()
                ? written.get().at(lunar.get().date(), zone)
                : ProposalDesk.timeOf(start, zone, "start");
        schedule.put("startAt", startAt.toString());
        input.text("end")
                .flatMap(end -> ProposeCreateTool.endOf(
                        end, startAt.atZoneSameInstant(zone).toLocalDate(), lunar.isPresent(), zone))
                .ifPresent(endAt -> schedule.put("endAt", endAt.toString()));
        schedule.put("allDay", lunar.isPresent() ? written.get().allDay() : start.length() <= 10);
        input.text("location").ifPresent(location -> schedule.put("location", location));
        input.text("notes").ifPresent(notes -> schedule.put("description", notes));
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        lunar.ifPresent(day -> ProposeCreateTool.lunarRules(day, input, context.turnText(), schedule));
        // 여정은 날 단위다 — 시각은 코스의 줄이 갖는다(개인 일정 제안과 같다).
        if (input.text("kind").filter("ITINERARY"::equalsIgnoreCase).isPresent()) {
            schedule.put("allDay", true);
        }
        input.text("repeat")
                .filter(repeat -> !schedule.has("recurrence"))
                .ifPresent(repeat -> schedule.put("recurrence", repeat));
        ProposalDesk.putWeekdays(input.texts("repeat_weekdays"), schedule);
        ProposalDesk.putRepeatUntil(input.text("repeat_until"), zone, schedule);
        input.integer("since_year").ifPresent(year -> schedule.put("anniversarySinceYear", year));
        ProposalDesk.putCourseStops(input.texts("stops"), maxCourseStops, schedule);
        ObjectNode ask = schedule.putObject("team");
        input.texts("with").forEach(ask.putArray("with")::add);
        input.bool("apply").ifPresent(apply -> ask.put("apply", apply));
        input.bool("editable").ifPresent(editable -> ask.put("editable", editable));
        return desk.proposeInTeams(context, event, new AskedTeams(available, true));
    }
}
