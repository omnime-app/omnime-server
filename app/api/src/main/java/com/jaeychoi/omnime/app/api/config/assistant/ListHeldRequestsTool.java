package com.jaeychoi.omnime.app.api.config.assistant;

import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolInput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.job.HeldInterpretations;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;

import lombok.RequiredArgsConstructor;

/**
 * 보관함 — 한도를 다 써서 붙잡아 둔 내 요청("보관함에 뭐 있어?"). 보기만 한다. 되살리기는 한도를 쓰는 일이라 앱의 보관함에서 고른다. 메신저
 * 방에서 붙잡힌 글은 남이 쓴 글이라 싣지 않는다 — 대화 에이전트에게 남의 글을 들이지 않는다.
 */
@RequiredArgsConstructor
public final class ListHeldRequestsTool implements AgentTool {
    static final int PAGE = 10;
    static final int TEXT_CHARS = 120;

    private static final ToolSpec SPEC = new ToolSpec(
            "list_held_requests",
            "List the user's own requests held because the monthly limit ran out (보관함). Read only.",
            List.of(),
            "보관함 보는 중");

    private final HeldInterpretations held;
    private final UserTimezoneResolver timezones;

    @Override
    public ToolSpec spec() {
        return SPEC;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        UUID me = context.principal().userId();
        ZoneId zone = timezones.timezoneOf(me);
        List<ToolEntity> requests = held.list(me, null, PAGE).content().stream()
                .filter(job -> job.roomOrigin() == null)
                .map(job -> entityOf(job, zone))
                .toList();
        return ToolOutput.of(requests);
    }

    private static ToolEntity entityOf(InterpretationJob job, ZoneId zone) {
        String text = job.messages().stream()
                .map(InterpretationMessage::text)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse("");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", text.length() > TEXT_CHARS ? text.substring(0, TEXT_CHARS) + "…" : text);
        fields.put("held_on", job.createdAt().atZone(zone).toLocalDate().toString());
        return new ToolEntity(AssistantKinds.HELD, job.id(), fields);
    }
}
