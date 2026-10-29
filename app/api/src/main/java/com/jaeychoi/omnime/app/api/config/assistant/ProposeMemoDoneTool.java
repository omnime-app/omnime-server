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
 * <p>자동 모드에서 확신이 하한(0.95)을 넘으면 카드 없이 바로 지운다({@link AutoApply}). <b>되돌리기는 없다</b> — 메모는 지우면 행이
 * 없어지고(지움 표시가 없다) 되살리는 길이 없다.
 */
@RequiredArgsConstructor
public final class ProposeMemoDoneTool implements AgentTool, ActionHandler {
    static final String KIND = "finish_memo";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_memo_done",
            "When the user says the work in a memo is done (or asks to remove a memo), show that memo on a card "
                    + "and ask if they mean it. Removed right away only when the user's settings allow it and you are"
                    + " sure; otherwise the user confirms it on the card.",
            List.of(ToolParam.ref("memo", AssistantKinds.MEMO, "the memo from list_memos"), AutoApply.CONFIDENCE),
            "메모 확인 카드 준비 중");

    private final Supplier<PendingActions> actions;
    private final GetMemo getMemo;
    private final DeleteMemo deleteMemo;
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
        Memo memo;
        try {
            memo = getMemo.get(context.principal().userId(), input.ref("memo"));
        } catch (MemoNotFoundException gone) {
            return ToolOutput.note("not_proposed", "NOT_FOUND");
        }
        ObjectNode payload = json.createObjectNode().put("memo", memo.id().toString());
        payload.putObject("shown").put("memoId", memo.id().toString()).put("text", memo.text());
        String head = "‘" + ActionCards.clipped(memo.text()) + "’ 메모를 다 한 일로 ";
        return autoApply.offer(
                actions.get(), context, KIND, payload, head + "지워요", head + "지웠어요", AutoApply.confidenceOf(input));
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
