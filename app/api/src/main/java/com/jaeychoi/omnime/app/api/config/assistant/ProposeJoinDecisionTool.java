package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolRejectedException;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.join.AcceptJoinRequest;
import com.jaeychoi.omnime.domain.team.join.DeclineJoinRequest;
import com.jaeychoi.omnime.domain.team.join.ListJoinRequests;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.view.TeamDetail;

import lombok.RequiredArgsConstructor;

/** 가입 신청 받기·거절 카드. 신청한 사람은 이름으로 받아 기다리는 신청에 서버가 맞춘다 — 둘 이상 맞거나 없으면 카드를 만들지 않는다. */
@RequiredArgsConstructor
public final class ProposeJoinDecisionTool implements AgentTool, ActionHandler {
    static final String KIND = "join_request";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_join_decision",
            "Propose accepting or declining one person's request to join a group. Only the group leader can. "
                    + "The user confirms it on a card.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.text("name", "the person's name as list_join_requests showed it"),
                    ToolParam.text("decision", "ACCEPT or DECLINE")),
            "가입 신청 답 준비 중");

    private final TeamDesk desk;
    private final ListJoinRequests listJoinRequests;
    private final AcceptJoinRequest acceptJoinRequest;
    private final DeclineJoinRequest declineJoinRequest;
    private final ScheduleMembers people;
    private final ObjectMapper json;
    private final SeveralGroups severalGroups;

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
        String decision = input.requireText("decision");
        if (!decision.equals("ACCEPT") && !decision.equals("DECLINE")) {
            throw ToolRejectedException.invalidInput("decision must be ACCEPT or DECLINE");
        }
        Optional<TeamDetail> owned = desk.ownedDetail(context, input.ref("team"));
        if (owned.isEmpty()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_OWNER);
        }
        Team team = owned.get().team();
        boolean accepting = decision.equals("ACCEPT");
        // 받기는 앱과 같은 규칙(AcceptJoinRequest) — 진행 중인 모임, 모임장의 요금제로 잰 자리가 남아 있어야 한다. 거절은 언제나 된다.
        if (accepting && !team.isActive()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ACTIVE);
        }
        if (accepting && owned.get().memberCount() >= owned.get().maxMembers()) {
            return ToolOutput.note("not_proposed", "GROUP_FULL");
        }
        List<TeamJoinRequest> requests =
                listJoinRequests.list(context.principal().userId(), team.id());
        Map<UUID, String> names = people.nicknamesOf(
                requests.stream().map(TeamJoinRequest::userId).toList());
        Map<UUID, String> byRequest = new LinkedHashMap<>();
        requests.forEach(request -> byRequest.put(request.id(), names.getOrDefault(request.userId(), "")));
        Optional<UUID> request = MemberNames.match(input.requireText("name"), byRequest);
        if (request.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SINGLE_REQUEST_BY_THAT_NAME");
        }
        UUID requester = requests.stream()
                .filter(one -> one.id().equals(request.get()))
                .findFirst()
                .orElseThrow()
                .userId();
        Optional<ToolOutput> ambiguous = severalGroups.refusal(
                context,
                team,
                teamId -> listJoinRequests.list(context.principal().userId(), teamId).stream()
                        .anyMatch(one -> one.userId().equals(requester)));
        if (ambiguous.isPresent()) {
            return ambiguous.get();
        }
        String person = byRequest.get(request.get());
        boolean accept = accepting;
        ObjectNode payload = json.createObjectNode()
                .put("team", team.id().toString())
                .put("request", request.get().toString())
                .put("accept", accept);
        // 신청한 사람·신청 id는 모임장이 앱의 가입 신청 목록에서 보는 그대로다(GET /v1/teams/{id}/join-requests).
        ActionCards.entry(
                payload.putObject("shown")
                        .put("teamId", team.id().toString())
                        .put("teamName", TeamDesk.nameOf(team))
                        .put("person", person)
                        .put("accept", accept),
                ActionCards.screen("team_members")
                        .put("teamId", team.id().toString())
                        .put("requestId", request.get().toString())
                        .put("userId", requester.toString()),
                null);
        return desk.offer(
                context,
                KIND,
                payload,
                person + "님의 ‘" + TeamDesk.nameOf(team) + "’ 가입 신청을 " + (accept ? "받아요" : "거절해요"));
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID teamId = UUID.fromString(payload.path("team").asText());
        UUID requestId = UUID.fromString(payload.path("request").asText());
        if (payload.path("accept").asBoolean()) {
            acceptJoinRequest.accept(userId, teamId, requestId);
        } else {
            declineJoinRequest.decline(userId, teamId, requestId);
        }
        return Optional.empty();
    }
}
