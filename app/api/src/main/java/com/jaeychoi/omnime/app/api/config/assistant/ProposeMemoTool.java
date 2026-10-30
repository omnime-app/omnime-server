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
import com.jaeychoi.omnime.domain.memo.BlankMemoTextException;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.WriteMemo;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * [메모에 넣기] 카드. "원단 구매"처럼 일정으로 만들기엔 때가 없는 일을 메모 얘기 없이 말했을 때, 언제 할지 묻는 답과 함께 내민다 — 사람이
 * 누르면 그때 메모장에 쓴다(2026-10-28 결정). 한도·길이는 누를 때 앱과 같은 {@link WriteMemo}가 본다. 남의 글을 읽은 턴의 "메모해 줘"도
 * 이 카드다({@link WriteMemoTool}).
 */
@RequiredArgsConstructor
public final class ProposeMemoTool implements AgentTool, ActionHandler {
    static final String KIND = "write_memo";

    private static final ToolSpec SPEC = new ToolSpec(
            "propose_memo",
            "Offer a [메모에 넣기] button for work with no time yet that the user did not ask to memo. "
                    + "Ask when to do it in the answer; the user taps the button to keep it as a memo instead.",
            List.of(ToolParam.text("text", "the memo, in the user's words")),
            "메모 카드 준비 중");

    private final Supplier<PendingActions> actions;
    private final WriteMemo writeMemo;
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
        return offer(context, input.requireText("text"));
    }

    /** [메모에 넣기] 카드를 남긴다 — 오염된 턴의 {@link WriteMemoTool}도 바로 쓰지 않고 이 카드를 낸다. */
    ToolOutput offer(ToolContext context, String said) {
        String text = said.strip();
        if (text.isEmpty()) {
            return ToolOutput.note("not_proposed", "BLANK");
        }
        // 누를 때 막힐 한도(개수·길이)는 카드를 내밀기 전에 같은 규칙으로 본다.
        try {
            writeMemo.check(context.principal().userId(), text);
        } catch (BlankMemoTextException blank) {
            return ToolOutput.note("not_proposed", "BLANK");
        } catch (PlanLimitExceededException full) {
            return ToolOutput.note("not_proposed", full.limit().name());
        }
        ObjectNode payload = json.createObjectNode().put("text", text);
        ObjectNode pad = ActionCards.screen("memo_pad");
        ActionCards.entry(
                payload.putObject("shown").put("text", text),
                pad,
                ActionCards.edit(pad, ActionCards.prefill().put("text", text)));
        return ActionCards.offer(actions.get(), context, KIND, payload, "‘" + ActionCards.clipped(text) + "’ 메모를 넣어요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        Memo memo = writeMemo.write(userId, payload.path("text").asText());
        return Optional.of(json.createObjectNode().put("memoId", memo.id().toString()));
    }
}
