package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.ManageScheduleMembers;

import lombok.RequiredArgsConstructor;

/** 함께하는 사람 빼기 카드. 사람은 이름으로 받아 서버가 맞춘다. 뺀 사람은 켜진 링크가 있으면 다시 들어올 수 있다 — 앱과 같다. */
@RequiredArgsConstructor
public final class ShareRemoveCard implements ActionHandler {
    static final String KIND = "share_remove";

    private final ShareDesk desk;
    private final ManageScheduleMembers manageMembers;
    private final ObjectMapper json;

    /** {@link ProposeShareTool}이 고른 일. 칸은 그 도구의 칸 그대로이고, 빠진 칸은 그 도구가 먼저 막았다. */
    ToolOutput propose(ToolInput input, ToolContext context) {
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ShareDesk.teamScheduleRefusal("not_proposed");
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
