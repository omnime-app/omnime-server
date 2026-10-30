package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamResponder;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;

import lombok.RequiredArgsConstructor;

/**
 * 모임 일정에 들어온 참여 신청 받기·거절 카드("민수 신청 받아 줘"). 일정 주인만 — 앱과 같다. 사람은 이름으로 받아 들어온 신청에 서버가 맞추고,
 * 나와 차단 사이인 사람은 맞추지 않는다. 신청한 사람에게 알림이 가서 사람이 누른다.
 */
@RequiredArgsConstructor
public final class ProposeApplicationDecisionTool implements AgentTool, ActionHandler {
    static final String KIND = "team_application";
    private static final Set<String> DECISIONS = Set.of("ACCEPT", "DECLINE");

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_application_decision",
            "Propose accepting or declining one person's request to join a group schedule the user made. "
                    + "The user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the group schedule"),
                    ToolParam.text("name", "the person's name as get_team_responses showed it"),
                    ToolParam.text("decision", "ACCEPT or DECLINE")),
            "참여 신청 답 준비 중");

    private final Supplier<PendingActions> actions;
    private final ViewTeamScheduleResponses responses;
    private final DecideTeamApplication decideTeamApplication;
    private final BlockedPeople blockedPeople;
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
        String decision = input.requireText("decision").strip().toUpperCase(Locale.ROOT);
        if (!DECISIONS.contains(decision)) {
            throw ToolRejectedException.invalidInput("decision must be ACCEPT or DECLINE");
        }
        UUID me = context.principal().userId();
        UUID scheduleId = input.ref("schedule");
        List<TeamResponder> applicants;
        try {
            applicants = responses.applications(me, scheduleId);
        } catch (ScheduleNotFoundException hidden) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        } catch (SchedulePermissionDeniedException notOwner) {
            return ToolOutput.note("not_proposed", "ONLY_THE_SCHEDULE_CREATOR_DECIDES");
        }
        Set<UUID> blocked = blockedPeople.of(me);
        Map<UUID, String> asking = new LinkedHashMap<>();
        applicants.stream()
                .filter(person -> !blocked.contains(person.userId()))
                .forEach(person -> asking.put(person.userId(), person.name() == null ? "" : person.name()));
        Optional<UUID> applicant = MemberNames.match(input.requireText("name"), asking);
        if (applicant.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SINGLE_REQUEST_BY_THAT_NAME");
        }
        String person = asking.get(applicant.get());
        ObjectNode payload = json.createObjectNode()
                .put("schedule", scheduleId.toString())
                .put("applicant", applicant.get().toString())
                .put("decision", decision);
        // 신청한 사람의 id는 앱의 참여자 화면처럼 차단 사이를 뺀 신청 목록에서 고른 것이다.
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", scheduleId.toString())
                        .put("person", person)
                        .put("decision", decision),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", scheduleId.toString())
                        .put("userId", applicant.get().toString()),
                null);
        String summary = person + "님의 참여 신청을 " + (decision.equals("ACCEPT") ? "받아요" : "거절해요");
        return ActionCards.offer(actions.get(), context, KIND, payload, summary);
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        UUID applicant = UUID.fromString(payload.path("applicant").asText());
        if (payload.path("decision").asText().equals("ACCEPT")) {
            decideTeamApplication.accept(userId, scheduleId, applicant);
        } else {
            decideTeamApplication.decline(userId, scheduleId, applicant);
        }
        return Optional.empty();
    }
}
