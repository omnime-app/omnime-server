package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.List;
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
                    ToolParam.text("start", "2026-11-04T19:00, or 2026-11-04 for an all-day schedule"),
                    ToolParam.optionalText("end", "same format as start"),
                    ToolParam.optionalText("location", "place"),
                    ToolParam.optionalText("kind", "PLAIN, TODO, CHALLENGE, ANNIVERSARY, or ITINERARY (default PLAIN)"),
                    ToolParam.texts("with", "member names to invite; empty means every member"),
                    ToolParam.flag("apply", "other members may ask to join"),
                    ToolParam.flag("editable", "participants may edit the schedule"),
                    ToolParam.integer("confidence", "0-100, how sure you are this is what the user wants")),
            "모임 일정 제안 만드는 중");

    private final ProposalDesk desk;
    private final AvailableTeams availableTeams;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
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
        input.text("kind").ifPresent(kind -> schedule.put("kind", kind));
        ObjectNode ask = schedule.putObject("team");
        input.texts("with").forEach(ask.putArray("with")::add);
        input.bool("apply").ifPresent(apply -> ask.put("apply", apply));
        input.bool("editable").ifPresent(editable -> ask.put("editable", editable));
        return desk.proposeInTeams(context, event, new AskedTeams(available, true));
    }
}
