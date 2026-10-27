package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentOutcome;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;

/**
 * 안내 에이전트가 전문 에이전트에게 일을 맡기는 도구({@code ask_<key>}).
 *
 * <p>맡은 에이전트는 같은 사람, 같은 대화로 돈다 — 신원과 참조 표가 그대로 이어지고, 권한도 같은 관문을 지난다.
 * 맡은 쪽이 다시 맡기지는 못한다(한 겹까지).
 */
public final class AskAgentTool implements AgentTool {
    private final AgentDefinition delegate;
    private final ToolSpec spec;
    private final Supplier<AgentRunner> runner;

    /** {@code runner}는 나중에 받는다 — 실행기가 관문을, 관문이 이 도구를 들고 있어 서로를 먼저 만들 수 없다. */
    public AskAgentTool(
            AgentDefinition delegate, String description, String progressLabel, Supplier<AgentRunner> runner) {
        this.delegate = delegate;
        this.spec = new ToolSpec(
                "ask_" + delegate.key(),
                description,
                List.of(ToolParam.text("task", "what to do, in the user's words plus anything already found")),
                progressLabel);
        this.runner = runner;
    }

    @Override
    public ToolSpec spec() {
        return spec;
    }

    @Override
    public ToolOutput execute(ToolInput input, ToolContext context) {
        if (context.depth() > 0) {
            throw ToolRejectedException.invalidInput("a delegated agent cannot delegate again");
        }
        AgentOutcome outcome =
                runner.get().run(delegate, context.delegatedTo(delegate.key()), List.of(), input.requireText("task"));
        Map<String, Object> notes = new LinkedHashMap<>();
        notes.put("summary", outcome.answer().orElse(""));
        notes.put("finished", outcome.ending() == AgentOutcome.Ending.ANSWERED);
        return new ToolOutput(List.of(), notes);
    }
}
