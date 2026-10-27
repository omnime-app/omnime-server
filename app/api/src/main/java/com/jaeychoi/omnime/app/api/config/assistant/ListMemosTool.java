package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.memo.ListMemos;
import com.jaeychoi.omnime.domain.memo.Memo;

import lombok.RequiredArgsConstructor;

/**
 * 내 메모장 — 앱의 메모 목록과 같은 조회의 첫 장이다. "원단 샀어"처럼 메모 얘기인지 말하지 않은 말이 메모의 일과 닿는지 보는 데 쓴다. 닿아
 * 보여도 바로 지우지 않고 "이 메모 말씀이세요?" 카드로 묻는다(2026-10-28 결정).
 */
@RequiredArgsConstructor
public final class ListMemosTool implements AgentTool {
    /** 한 번에 보는 수. 메모장은 최근 것부터라 이만큼이면 대개 닿는 메모가 들어 있다. */
    static final int PAGE = 30;
    /** 메모 한 장에서 모델에게 보이는 글 길이. 무엇의 메모인지 알아볼 만큼이다. */
    static final int TEXT_CHARS = 200;

    private static final ToolSpec SPEC = new ToolSpec(
            "list_memos",
            "List the user's memo pad (메모), newest first. Memos are loose to-dos with no time yet.",
            List.of(),
            "메모 보는 중");

    private final ListMemos listMemos;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        var userId = context.principal().userId();
        ZoneId zone = timezones.timezoneOf(userId);
        List<ToolEntity> memos = listMemos.list(userId, null, PAGE).content().stream()
                .map(memo -> entityOf(memo, zone))
                .toList();
        return ToolOutput.of(memos);
    }

    private static ToolEntity entityOf(Memo memo, ZoneId zone) {
        Map<String, Object> fields = new LinkedHashMap<>();
        String text = memo.text();
        fields.put("text", text.length() > TEXT_CHARS ? text.substring(0, TEXT_CHARS) + "…" : text);
        fields.put("written", memo.writtenAt().atZone(zone).toLocalDate().toString());
        return new ToolEntity(AssistantKinds.MEMO, memo.id(), fields);
    }
}
