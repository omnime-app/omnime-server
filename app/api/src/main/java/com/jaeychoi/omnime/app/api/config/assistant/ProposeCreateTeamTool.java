package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.ActionHandler;
import com.jaeychoi.omnime.domain.assistant.action.ActionNoLongerReversibleException;
import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.moderation.word.ContentFilter;
import com.jaeychoi.omnime.domain.team.InvalidTeamException;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;
import com.jaeychoi.omnime.domain.team.manage.CreatedTeam;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamNotAloneException;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 모임 만들기 카드. 이름·설명·색만 받고 나머지는 앱의 기본값(비공개·모임장이 받으면·끝나는 날 없음)이다. 모임 수 한도는 카드를 내밀기
 * 전에 {@link CreateTeam#requireRoom}과 같은 셈으로 보고({@code TEAM_LIMIT}), 누를 때 다시 본다.
 * 이름·설명은 남에게 보이는 글이라 앱의 만들기 화면처럼 금칙어를 본다 — 남길 때 한 번, 누를 때 다시.
 *
 * <p>만든 사람만 있는 새 모임이라 자동 모드에서 확신이 하한을 넘으면 카드 없이 바로 만든다({@link AutoApply}). 되돌리기는 앱의
 * 삭제와 같은 {@link DeleteTeam}이고(7일 삭제 대기, 모임 수에 세지 않는다), 그사이 멤버가 들었거나 가입 신청이 왔으면 되돌리지
 * 않는다 — 남에게 닿는다.
 */
@RequiredArgsConstructor
public final class ProposeCreateTeamTool implements AgentTool, ActionHandler {
    static final String KIND = "create_team";
    /** 색을 말하지 않았을 때. 앱의 모임 색 고르기 첫 칸이다. */
    static final String DEFAULT_COLOR = "#FF8A00";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_create_team",
            "Create a new group with the user as its leader. Applied right away when the user's settings allow it;"
                    + " otherwise the user confirms it on a card.",
            List.of(
                    ToolParam.text("name", "group name, up to 20 characters"),
                    ToolParam.optionalText("description", "up to 100 characters"),
                    ToolParam.optionalText("color", "#RRGGBB, only if the user named a color"),
                    AutoApply.CONFIDENCE),
            "모임 만들기 준비 중");

    private final TeamDesk desk;
    private final ContentFilter words;
    private final CreateTeam createTeam;
    private final DeleteTeam deleteTeam;
    private final ObjectMapper json;
    private final AutoApply autoApply;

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
        TeamDraft draft;
        try {
            draft = draftOf(
                    input.requireText("name"),
                    input.text("description").orElse(null),
                    input.text("color").orElse(DEFAULT_COLOR));
        } catch (InvalidTeamException wrong) {
            return ToolOutput.note("not_proposed", wrong.reason().name());
        }
        if (!TeamDesk.allowed(words, draft)) {
            return ToolOutput.note("not_proposed", TeamDesk.NOT_ALLOWED);
        }
        try {
            createTeam.requireRoom(context.principal().userId());
        } catch (PlanLimitExceededException full) {
            return ToolOutput.note("not_proposed", full.limit().name());
        }
        ObjectNode payload = json.createObjectNode();
        payload.put("name", draft.name());
        payload.put("description", draft.description());
        payload.put("color", draft.color());
        ObjectNode shown = payload.deepCopy();
        ObjectNode prefill = ActionCards.prefill()
                .put("name", draft.name())
                .put("description", draft.description())
                .put("color", draft.color());
        ActionCards.entry(
                shown, ActionCards.screen("team_create"), ActionCards.edit(ActionCards.screen("team_create"), prefill));
        payload.set("shown", shown);
        return desk.offerOrApply(
                autoApply,
                context,
                KIND,
                payload,
                "‘" + draft.name() + "’ 모임을 만들어요",
                "‘" + draft.name() + "’ 모임을 만들었어요",
                AutoApply.confidenceOf(input));
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        CreatedTeam created = createTeam.create(
                userId,
                draftOf(
                        payload.path("name").asText(),
                        payload.path("description").isNull()
                                ? null
                                : payload.path("description").asText(null),
                        payload.path("color").asText()));
        return Optional.of(
                json.createObjectNode().put("teamId", created.team().id().toString()));
    }

    /** 만든 모임을 지워 되돌린다 — 재료는 필요 없고 모임 id는 실행이 돌려준 것이다. */
    @Override
    public Optional<JsonNode> undoOf(UUID userId, JsonNode payload) {
        return Optional.of(json.createObjectNode());
    }

    @Override
    public void undo(UUID userId, JsonNode payload, JsonNode undo, Optional<JsonNode> result) {
        UUID teamId = UUID.fromString(result.orElseThrow(() -> new IllegalStateException("created team has no id"))
                .path("teamId")
                .asText());
        try {
            // 멤버·신청은 지우는 잠금 안에서 본다 — 밖에서 보면 그사이 든 사람의 모임을 지운다.
            deleteTeam.deleteIfAlone(userId, teamId);
        } catch (TeamNotAloneException notAlone) {
            throw new ActionNoLongerReversibleException("the group has other people now");
        }
    }

    private static TeamDraft draftOf(String name, String description, String color) {
        return new TeamDraft(name, description, null, color, null, null, null, null);
    }
}
