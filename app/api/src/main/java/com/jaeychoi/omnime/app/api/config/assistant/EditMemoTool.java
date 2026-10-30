package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.memo.BlankMemoTextException;
import com.jaeychoi.omnime.domain.memo.EditMemo;
import com.jaeychoi.omnime.domain.memo.GetMemo;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/**
 * 메모 고치기 — {@link WriteMemoTool}처럼 사람이 그 메모를 고치라고 <b>직접 말했을 때만</b> 바로 한다. 길이는 앱과 같은 {@link EditMemo}가 본다.
 *
 * <p><b>남의 글을 읽은 턴에는 바로 고치지 않고 메모 고치기 카드({@value #KIND})를 낸다</b>({@link AutoApply#askedFirst}) — 고칠 글이 남의 글에 숨은
 * 지시가 정한 것일 수 있어 사람이 보고 누른다. 카드는 앞 글과 고칠 글을 보이고, 누르면 같은 {@link EditMemo}로 그 사람의 메모를 고친다. 카드 본문은 그
 * 메모를({@code shown.open}), [수정하기]는 고칠 글을 채운 메모 편집을({@code shown.edit}) 연다.
 */
@RequiredArgsConstructor
public final class EditMemoTool implements AgentTool, ActionHandler {
    static final String KIND = "edit_memo";

    private static final ToolSpec SPEC = new ToolSpec(
            "edit_memo",
            "Rewrite a memo right away. Only when the user explicitly asked to change that memo.",
            List.of(
                    ToolParam.ref("memo", AssistantKinds.MEMO, "the memo from list_memos"),
                    ToolParam.text("text", "the whole new memo text")),
            "메모 고치는 중");

    private final Supplier<PendingActions> actions;
    private final GetMemo getMemo;
    private final EditMemo editMemo;
    private final ObjectMapper json;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public boolean cardWhenTainted() {
        return true;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        if (context.tainted()) {
            return AutoApply.askedFirst(offer(context, input.ref("memo"), input.requireText("text")));
        }
        Memo memo;
        try {
            memo = editMemo.edit(context.principal().userId(), input.ref("memo"), input.requireText("text"));
        } catch (MemoNotFoundException gone) {
            return ToolOutput.note("not_edited", "NOT_FOUND");
        } catch (BlankMemoTextException blank) {
            return ToolOutput.note("not_edited", "BLANK");
        } catch (PlanLimitExceededException tooLong) {
            return ToolOutput.note("not_edited", tooLong.limit().name());
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", memo.text());
        fields.put("edited", true);
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.MEMO, memo.id(), fields)));
    }

    /** 메모 고치기 카드 — 그 사람의 메모일 때만. 길이는 누를 때 {@link EditMemo}가 본다. */
    private ToolOutput offer(ToolContext context, UUID memoId, String said) {
        String text = said.strip();
        if (text.isEmpty()) {
            return ToolOutput.note("not_edited", "BLANK");
        }
        Memo memo;
        try {
            memo = getMemo.get(context.principal().userId(), memoId);
        } catch (MemoNotFoundException gone) {
            return ToolOutput.note("not_edited", "NOT_FOUND");
        }
        String id = memo.id().toString();
        ObjectNode payload = json.createObjectNode().put("memo", id).put("text", text);
        ObjectNode shown = payload.putObject("shown")
                .put("memoId", id)
                .put("before", memo.text())
                .put("text", text);
        shown.putObject("open").put("screen", "memo").put("memoId", id);
        shown.putObject("edit").put("screen", "memo_editor").put("memoId", id).put("text", text);
        return ActionCards.offer(
                actions.get(), context, KIND, payload, "‘" + ActionCards.clipped(memo.text()) + "’ 메모를 고쳐요");
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Optional<JsonNode> execute(UUID userId, JsonNode payload, JsonNode input) {
        Memo memo = editMemo.edit(
                userId,
                UUID.fromString(payload.path("memo").asText()),
                payload.path("text").asText());
        return Optional.of(json.createObjectNode().put("memoId", memo.id().toString()));
    }
}
