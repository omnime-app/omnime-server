package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;

import lombok.RequiredArgsConstructor;

/** 이번 달 AI 요청을 몇 번 썼고 몇 번까지인지, 언제 다시 차는지 — 설정의 사용량 화면과 같은 값이다. */
@RequiredArgsConstructor
public final class GetUsageTool implements AgentTool {
    private static final ToolSpec SPEC = new ToolSpec(
            "get_usage",
            "How many requests to you the user has used this period, the limit, and the day it resets.",
            List.of(),
            "사용량 보는 중");

    private final InterpretationQuota quota;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("used", quota.used(me));
        notes.put("limit", quota.limit(me));
        notes.put(
                "resets_on",
                quota.resetsAt(me)
                        .atZone(timezones.timezoneOf(me))
                        .toLocalDate()
                        .toString());
        return new ToolOutput(List.of(), notes);
    }
}
