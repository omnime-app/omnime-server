package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.List;
import java.util.Optional;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.memo.DeleteMemo;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;

import lombok.RequiredArgsConstructor;

/**
 * "이 메모 말씀이세요?" 카드. 메모의 일을 다 했다는 말("원단 샀어")이 메모 하나와 닿을 때, 그 메모를 보이며 묻는다 — 사람이 누르면 그 메모를
 * 지운다(메모에는 끝냄 상태가 없다, 2026-10-28 결정). 메모를 지우는 일은 언제나 이 도구를 거친다. 지우기는 앱과 같은 {@link DeleteMemo}다.
 *
 * <p><b>언제나 카드다</b> — 자동 모드여도 바로 지우지 않는다({@link AutoApply}의 표에 없다). 메모는 지우면 행이 없어지고(지움 표시가 없다)
 * 되살리는 길이 없어, 사람이 누른 것만 지운다(2026-10-29 사용자).
 */
@RequiredArgsConstructor
public final class ProposeMemoDoneTool implements AgentTool, ActionHandler {
    static final String KIND = "finish_memo";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_memo_done",
            "When the user says the work in a memo is done (or asks to remove a memo), show that memo on a card "
                    + "and ask if they mean it. The memo is removed only when the user confirms the card.",
            List.of(ToolParam.ref("memo", AssistantKinds.MEMO, "the memo from list_memos")),
            "메모 확인 카드 준비 중");

    private final Supplier<PendingActions> actions;
    private final GetMemo getMemo;
    private final DeleteMemo deleteMemo;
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
        Memo memo;
        try {
            memo = getMemo.get(context.principal().userId(), input.ref("memo"));
        } catch (MemoNotFoundException gone) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        ObjectNode payload = json.createObjectNode().put("memo", memo.id().toString());
        ActionCards.entry(
                payload.putObject("shown").put("memoId", memo.id().toString()).put("text", memo.text()),
                ActionCards.screen("memo_detail").put("memoId", memo.id().toString()),
                null);
        return ActionCards.offer(
                actions.get(), context, KIND, payload, "‘" + ActionCards.clipped(memo.text()) + "’ 메모를 다 한 일로 지워요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        deleteMemo.delete(userId, UUID.fromString(payload.path("memo").asText()));
        return Optional.empty();
    }
}
