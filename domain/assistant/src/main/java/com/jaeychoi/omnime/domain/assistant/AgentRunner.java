package com.jaeychoi.omnime.domain.assistant;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.assistant.tool.RunTrail;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolGate;
import com.jaeychoi.omnime.domain.assistant.tool.ToolResult;
import com.jaeychoi.omnime.domain.assistant.tool.ToolSpec;

import lombok.RequiredArgsConstructor;

/**
 * 에이전트 반복: 모델에게 묻고, 모델이 부탁한 도구를 관문을 거쳐 실행하고, 결과를 붙여 다시 묻는다. 모델이 도구 부탁 없이
 * 답하면 끝난다. 끝 답은 내보내기 전에 한 번 맞춰 본다({@link AnswerCheck}).
 *
 * <p>판단은 모델이, 실행과 권한과 멈추기는 여기가 한다. 무엇을 다루는지는 모른다 — 정의와 도구가 정한다.
 */
@RequiredArgsConstructor
public final class AgentRunner {
    private final AgentModel model;
    private final ToolGate gate;
    private final AgentPrompts prompts;
    private final AgentProgress progress;
    private final AnswerCheck check;
    private final Clock clock;

    public AgentRunner(AgentModel model, ToolGate gate, AgentPrompts prompts, AgentProgress progress) {
        this(model, gate, prompts, progress, AnswerCheck.NONE, Clock.systemUTC());
    }

    public AgentRunner(
            AgentModel model, ToolGate gate, AgentPrompts prompts, AgentProgress progress, AnswerCheck check) {
        this(model, gate, prompts, progress, check, Clock.systemUTC());
    }

    public AgentRunner(AgentModel model, ToolGate gate, AgentPrompts prompts, AgentProgress progress, Clock clock) {
        this(model, gate, prompts, progress, AnswerCheck.NONE, clock);
    }

    /**
     * @param history 이 대화의 앞 줄들. 기억 상한으로 이미 자른 것을 받는다
     */
    public AgentOutcome run(
            AgentDefinition definition, ToolContext given, List<AgentMessage> history, String userText) {
        // 맡긴 에이전트는 맡긴 쪽의 남은 시간 안에서 돈다 — 둘 중 이른 때에 멈춘다.
        ToolContext context =
                given.until(clock.instant().plus(definition.limits().maxDuration()));
        List<ToolSpec> tools = gate.specsFor(definition);
        String systemPrompt = prompts.textOf(definition.promptKey(), context);
        AgentLimits limits = definition.limits();

        List<AgentMessage> messages = new ArrayList<>(history);
        List<AgentMessage> added = new ArrayList<>();
        append(messages, added, AgentMessage.user(userText));
        int toolCalls = 0;
        Instant deadline = context.deadline().orElseThrow();
        int madeBefore = context.trail().all().size();
        boolean checked = false;

        for (int step = 0; step < limits.maxSteps(); step++) {
            if (!clock.instant().isBefore(deadline)) {
                return new AgentOutcome(Optional.empty(), added, AgentOutcome.Ending.TIME_LIMIT, toolCalls);
            }
            AgentModelReply reply = model.next(new AgentModelRequest(
                    definition.key(), systemPrompt, messages, tools, context.principal(), context.images()));
            if (!reply.hasToolCalls()) {
                if (!checked) {
                    checked = true;
                    List<RunTrail.Produced> made = context.trail().all();
                    Optional<String> correction =
                            check.correctionOf(reply.text(), made.subList(madeBefore, made.size()));
                    if (correction.isPresent()) {
                        // 어긋난 답과 고칠 말은 이번 물음에만 싣고 대화에는 남기지 않는다 — 다음 턴이 틀린 답을 앞 말로 읽지 않게.
                        messages.add(AgentMessage.assistant(reply.text(), List.of()));
                        messages.add(AgentMessage.user(correction.get()));
                        continue;
                    }
                }
                append(messages, added, AgentMessage.assistant(reply.text(), List.of()));
                Optional<String> answer =
                        definition.answersInWords() && !reply.text().isBlank()
                                ? Optional.of(reply.text())
                                : Optional.empty();
                return new AgentOutcome(answer, added, AgentOutcome.Ending.ANSWERED, toolCalls);
            }

            int room = Math.min(limits.maxToolCallsPerStep(), limits.maxToolCalls() - toolCalls);
            List<ToolCall> taken = reply.toolCalls().stream().limit(room).toList();
            append(messages, added, AgentMessage.assistant(reply.text(), taken));
            for (ToolCall call : taken) {
                gate.progressLabelOf(call.name()).ifPresent(label -> progress.toolStarted(context, label));
                ToolResult result = gate.call(definition, context, call);
                append(messages, added, AgentMessage.toolResult(call.id(), result.content()));
                toolCalls++;
            }
            if (toolCalls >= limits.maxToolCalls()) {
                return new AgentOutcome(Optional.empty(), added, AgentOutcome.Ending.TOOL_LIMIT, toolCalls);
            }
        }
        return new AgentOutcome(Optional.empty(), added, AgentOutcome.Ending.STEP_LIMIT, toolCalls);
    }

    private static void append(List<AgentMessage> messages, List<AgentMessage> added, AgentMessage message) {
        messages.add(message);
        added.add(message);
    }
}
