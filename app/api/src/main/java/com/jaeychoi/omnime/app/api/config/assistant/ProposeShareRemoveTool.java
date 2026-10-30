package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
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
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ManageScheduleMembers;

import lombok.RequiredArgsConstructor;

/** 함께하는 사람 빼기 카드. 사람은 이름으로 받아 서버가 맞춘다. 뺀 사람은 켜진 링크가 있으면 다시 들어올 수 있다 — 앱과 같다. */
@RequiredArgsConstructor
public final class ProposeShareRemoveTool implements AgentTool, ActionHandler {
    static final String KIND = "share_remove";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_share_remove",
            "Propose removing one person from a personal schedule the user shared. The user confirms it on a card.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule"),
                    ToolParam.text("name", "the person's name as list_sharing showed it")),
            "공유에서 빼기 준비 중");

    private final ShareDesk desk;
    private final ManageScheduleMembers manageMembers;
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
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ToolOutput.note("not_proposed", ShareDesk.TEAM_SCHEDULE);
        }
        Optional<UUID> member = MemberNames.match(input.requireText("name"), owned.others());
        if (member.isEmpty()) {
            return ToolOutput.note("not_proposed", "NO_SINGLE_PERSON_BY_THAT_NAME");
        }
        String person = owned.others().get(member.get());
        ObjectNode payload = json.createObjectNode()
                .put("schedule", owned.scheduleId().toString())
                .put("member", member.get().toString());
        // 사람 id는 공유 화면처럼 차단 사이를 뺀 함께하는 사람에서 고른 것이다(ShareDesk.Owned#others).
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", owned.scheduleId().toString())
                        .put("title", owned.title())
                        .put("person", person),
                ActionCards.screen("schedule_detail")
                        .put("scheduleId", owned.scheduleId().toString())
                        .put("userId", member.get().toString()),
                null);
        return desk.offer(context, KIND, payload, person + "님을 ‘" + ActionCards.clipped(owned.title()) + "’ 공유에서 빼요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        manageMembers.remove(
                userId,
                UUID.fromString(payload.path("schedule").asText()),
                UUID.fromString(payload.path("member").asText()));
        return Optional.empty();
    }
}
