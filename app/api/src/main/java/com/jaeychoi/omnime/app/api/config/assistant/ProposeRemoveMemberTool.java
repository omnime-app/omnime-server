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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.AskedTeamMembers;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;

import lombok.RequiredArgsConstructor;

/**
 * 멤버 내보내기 카드. 사람은 이름으로 받아 그 모임의 다른 멤버({@link AskedTeamMembers}, 나와 차단 사이는 빠진다)에 서버가 맞춘다.
 * 그 사람이 만든 일정이 넘어가는 규칙은 앱의 내보내기 그대로다.
 */
@RequiredArgsConstructor
public final class ProposeRemoveMemberTool implements AgentTool, ActionHandler {
    static final String KIND = "remove_member";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_remove_member",
            "Propose removing one member from a group. Only the group leader can. The user confirms it on a card.",
            List.of(
                    ToolParam.ref("team", AssistantKinds.TEAM, "the group"),
                    ToolParam.text("name", "the member's name as list_team_members showed it")),
            "멤버 내보내기 준비 중");

    private final TeamDesk desk;
    private final AskedTeamMembers members;
    private final KickTeamMember kickTeamMember;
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
        Optional<Team> owned = desk.owned(context, input.ref("team"));
        if (owned.isEmpty()) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_OWNER);
        }
        Team team = owned.get();
        if (team.isPendingDelete()) {
            return ToolOutput.note("not_proposed", TeamDesk.DELETED);
        }
        Map<UUID, String> others = new LinkedHashMap<>();
        members.of(context.principal().userId(), team.id())
                .forEach(member -> others.put(member.userId(), member.nickname()));
        Optional<UUID> member = MemberNames.match(input.requireText("name"), others);
        if (member.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SINGLE_MEMBER_BY_THAT_NAME");
        }
        UUID picked = member.get();
        Optional<ToolOutput> ambiguous = severalGroups.refusal(
                context, team, teamId -> members.of(context.principal().userId(), teamId).stream()
                        .anyMatch(one -> one.userId().equals(picked)));
        if (ambiguous.isPresent()) {
            return ambiguous.get();
        }
        String person = others.get(member.get());
        ObjectNode payload = json.createObjectNode()
                .put("team", team.id().toString())
                .put("member", member.get().toString());
        // 멤버 id는 앱의 멤버 목록처럼 차단 사이를 뺀 목록에서 고른 것이다(AskedTeamMembers).
        ActionCards.entry(
                payload.putObject("shown")
                        .put("teamId", team.id().toString())
                        .put("teamName", TeamDesk.nameOf(team))
                        .put("person", person),
                ActionCards.screen("team_members")
                        .put("teamId", team.id().toString())
                        .put("userId", member.get().toString()),
                null);
        return desk.offer(context, KIND, payload, person + "님을 ‘" + TeamDesk.nameOf(team) + "’에서 내보내요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        kickTeamMember.kick(
                userId,
                UUID.fromString(payload.path("team").asText()),
                UUID.fromString(payload.path("member").asText()));
        return Optional.empty();
    }
}
