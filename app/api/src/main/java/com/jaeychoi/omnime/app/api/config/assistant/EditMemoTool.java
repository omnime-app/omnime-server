package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolParam;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.memo.BlankMemoTextException;
import com.jaeychoi.omnime.domain.memo.EditMemo;
import com.jaeychoi.omnime.domain.memo.Memo;
import com.jaeychoi.omnime.domain.memo.MemoNotFoundException;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

import lombok.RequiredArgsConstructor;

/** 메모 고치기 — {@link WriteMemoTool}처럼 사람이 그 메모를 고치라고 <b>직접 말했을 때만</b> 바로 한다. 길이는 앱과 같은 {@link EditMemo}가 본다. */
@RequiredArgsConstructor
public final class EditMemoTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "edit_memo",
            "Rewrite a memo right away. Only when the user explicitly asked to change that memo.",
            List.of(
                    ToolParam.ref("memo", AssistantKinds.MEMO, "the memo from list_memos"),
                    ToolParam.text("text", "the whole new memo text")),
            "메모 고치는 중");

    private final EditMemo editMemo;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        Optional<ToolOutput> refused = AutoApply.refusedWhenTainted(context, "not_edited");
        if (refused.isPresent()) {
            return refused.get();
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
}
