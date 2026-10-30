package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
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
 * 메모를 바로 쓴다 — 사람이 "메모해 줘"라고 <b>직접 말했을 때만</b>. 내 메모장에만 쓰고 남에게 닿지 않으며 지우면 그만이라 카드를 거치지
 * 않는다. 메모 얘기 없이 시간이 없는 일을 말했다면 이것이 아니라 {@link ProposeMemoTool}로 묻는다(2026-10-28 결정). 한도·길이는 앱과 같은
 * {@link WriteMemo}가 본다.
 *
 * <p><b>남의 글을 읽은 턴에는 바로 쓰지 않고 [메모에 넣기] 카드를 낸다</b>({@link AutoApply#askedFirst}) — "토요일 모임 일정 보고 메모해 줘"처럼
 * 남이 쓴 글을 옮겨 적는 메모는 그 글의 숨은 지시가 정한 글일 수 있어, 사람이 카드에서 보고 누른다.
 */
@RequiredArgsConstructor
public final class WriteMemoTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "write_memo",
            "Write a memo right away. Only when the user explicitly asked for a memo (메모해 줘, 메모에 적어 줘).",
            List.of(ToolParam.text("text", "the memo, in the user's words")),
            "메모 쓰는 중");

    private final WriteMemo writeMemo;
    private final ProposeMemoTool proposeMemo;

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
            return AutoApply.askedFirst(proposeMemo.offer(context, input.requireText("text")));
        }
        Memo memo;
        try {
            memo = writeMemo.write(context.principal().userId(), input.requireText("text"));
        } catch (BlankMemoTextException blank) {
            return ToolOutput.note("not_written", "BLANK");
        } catch (PlanLimitExceededException full) {
            return ToolOutput.note("not_written", full.limit().name());
        }
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", memo.text());
        fields.put("written", true);
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.MEMO, memo.id(), fields)));
    }
}
