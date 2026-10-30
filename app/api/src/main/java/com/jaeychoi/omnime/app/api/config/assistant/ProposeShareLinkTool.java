package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.app.api.config.SharingProperties;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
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
public final class ProposeShareLinkTool implements AgentTool, ActionHandler {
    static final String KIND = "share_link";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_share_link",
            "Propose a new invite link for a personal schedule of the user. The user confirms it on a card and "
                    + "gets the link there; you never see it.",
            List.of(
                    ToolParam.ref("schedule", AssistantKinds.SCHEDULE, "the schedule"),
                    ToolParam.optionalText("role", "VIEW (default), CHECK (tick off only) or EDIT")),
            "공유 링크 준비 중");

    private final ShareDesk desk;
    private final CreateShareLink createShareLink;
    private final ViewSchedule viewSchedule;
    private final ContentFilter words;
    private final SharingProperties sharing;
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
        ScheduleRole role = ShareDesk.roleOf(input.text("role").orElse("VIEW"));
        Optional<ShareDesk.Owned> found = desk.owned(context, input.ref("schedule"));
        if (found.isEmpty()) {
            return ToolOutput.note("not_proposed", ShareDesk.NOT_OWNER);
        }
        ShareDesk.Owned owned = found.get();
        if (owned.ofTeam()) {
            return ToolOutput.note("not_proposed", ShareDesk.TEAM_SCHEDULE);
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
