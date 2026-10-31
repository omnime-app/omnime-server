package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.ViewSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.IssuedShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkOptions;

import lombok.RequiredArgsConstructor;

/**
 * 새 공유 링크 카드. 자리(보기만·체크만·편집)만 고르고 나머지는 앱의 "＋ 새 링크" 기본값이다. 누르면 그때 링크를 만들어 <b>누른 사람에게만</b>
 * 주소를 돌려준다 — 모델에게는 주소가 가지 않는다. 링크가 생기면 제목이 남에게 보이니 앱처럼 누를 때 금칙어를 본다. 한도·모임 일정은
 * 앱과 같은 {@link CreateShareLink}가 막는다.
 */
@RequiredArgsConstructor
public final class ShareLinkCard implements ActionHandler {
    static final String KIND = "share_link";

    private final ShareDesk desk;
    private final CreateShareLink createShareLink;
    private final ViewSchedule viewSchedule;
    private final ContentFilter words;
    private final SharingProperties sharing;
    private final ObjectMapper json;

    /** {@link ProposeShareTool}이 고른 일. 칸은 그 도구의 칸 그대로이고, 빠진 칸은 그 도구가 먼저 막았다. */
    ToolOutput propose(ToolInput input, ToolContext context) {
        ScheduleRole role = ShareDesk.roleOf(input.text("role").orElse("VIEW"));
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ShareDesk.teamScheduleRefusal("not_proposed");
        }
        // 앱의 링크 만들기와 같은 요금제 규칙(CreateShareLink) — 내어 줄 수 있는 자리, 이 일정에 켜 둘 수 있는 링크 수. 공유 중인 일정
        // 수는 누를 때 본다.
        if (!owned.allows(role)) {
            return ToolOutput.note("not_proposed", ShareDesk.ROLE_NOT_IN_PLAN);
        }
        if (owned.sharing().links().size() >= owned.sharing().allowance().activeSharePerSchedule()) {
            return ToolOutput.note("not_proposed", "SHARE_LINK_LIMIT");
        }
        ObjectNode payload = json.createObjectNode()
                .put("schedule", owned.scheduleId().toString())
                .put("role", role.name());
        ObjectNode detail = ActionCards.screen("schedule_detail")
                .put("scheduleId", owned.scheduleId().toString());
        ActionCards.entry(
                payload.putObject("shown")
                        .put("scheduleId", owned.scheduleId().toString())
                        .put("title", owned.title())
                        .put("role", role.name()),
                detail,
                ActionCards.edit(detail, ActionCards.prefill().put("role", role.name())));
        return desk.offer(
                context,
                KIND,
                payload,
                "‘" + ActionCards.clipped(owned.title()) + "’ " + ShareDesk.labelOf(role) + " 링크를 만들어요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        UUID scheduleId = UUID.fromString(payload.path("schedule").asText());
        words.requireAllowed(
                "title", viewSchedule.view(userId, scheduleId).schedule().title());
        IssuedShareLink issued = createShareLink.create(
                userId,
                scheduleId,
                ShareLinkOptions.of(ScheduleRole.valueOf(payload.path("role").asText()), null));
        return Optional.of(json.createObjectNode()
                .put("linkId", issued.link().id().toString())
                .put("url", sharing.urlOf(issued.token())));
    }
}
