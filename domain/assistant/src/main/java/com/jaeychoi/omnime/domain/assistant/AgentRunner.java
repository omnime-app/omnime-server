package com.jaeychoi.omnime.domain.assistant;

import java.time.Clock;
import java.time.Duration;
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
    /**
     * 상한에 닿은 뒤 한 번 더 부를 때 붙는 덧말 — 이번에는 도구 없이 위의 도구 결과대로 말로. 그 부르기에만 실린다. "못 한 것"을 앞세우면 카드를
     * 만들어 놓고도 "등록하지 못했어요"라고 했다(실측 10-31 세 번째) — 결과에 있는 대로 말하게 한다.
     */
    static final String WRAP_UP = "(No more tool calls are possible in this turn. Answer the user now in words,"
            + " exactly as the tool results above show: what was made or done, and only if something the user asked"
            + " was not reached yet, that they can ask again for it.)";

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

        // 도구를 부를 수 있는 부르기는 maxSteps번이고, 상한에 닿으면 도구 없이 말로만 답하는 부르기를 한 번 더 한다 — 상한에서 그냥 멈추면 만든
        // 카드가 있어도 말 한마디 없이 끝난다(실측 10-31: 조깅 다섯 건 중 두 건을 만들고 도구 호출 상한에서 빈 답). 말로만 답하는 부르기를 상한
        // 안에 두었더니 도구 한 번이 줄어, 거절된 부르기를 고쳐 다시 부를 틈이 없었다(실측 10-31 세 번째: 조율 답을 한 번 거절당하고 끝). 덧말은
        // 그 부르기에만 실리고 대화에는 남지 않는다.
        int steps = limits.maxSteps() + 1;
        boolean wrapUpSaid = false;
        for (int step = 0; step < steps; step++) {
            if (!clock.instant().isBefore(deadline)) {
                return new AgentOutcome(Optional.empty(), added, AgentOutcome.Ending.TIME_LIMIT, toolCalls);
            }
            boolean answerOnly = step >= limits.maxSteps() || toolCalls >= limits.maxToolCalls();
            if (answerOnly && !wrapUpSaid && definition.answersInWords()) {
                wrapUpSaid = true;
                messages.add(AgentMessage.user(WRAP_UP));
            }
            AgentModelReply reply = model.next(new AgentModelRequest(
                    definition.key(),
                    systemPrompt,
                    messages,
                    tools,
                    context.principal(),
                    context.allImages(),
                    answerOnly,
                    context.meter().turnId()));
            context.meter().modelCalled(reply.usage());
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
                        // 고칠 기회는 한 번 — 마지막 부르기에서 걸렸으면 한 번 더 부른다(그것도 말로만).
                        steps = Math.max(steps, step + 2);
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
            if (answerOnly) {
                // 도구를 끄라고 했는데도 불렀다 — 실행하지 않고 상한으로 끝낸다.
                break;
            }

            int room = Math.min(limits.maxToolCallsPerStep(), limits.maxToolCalls() - toolCalls);
            List<ToolCall> taken = reply.toolCalls().stream().limit(room).toList();
            append(messages, added, AgentMessage.assistant(reply.text(), taken));
            for (ToolCall call : taken) {
                gate.progressLabelOf(call.name()).ifPresent(label -> progress.toolStarted(context, label));
                Instant started = clock.instant();
                ToolResult result = gate.call(definition, context, call);
                context.meter()
                        .toolCalled(
                                definition.key(),
                                call.name(),
                                result.outcome(),
                                Duration.between(started, clock.instant()).toMillis());
                append(messages, added, AgentMessage.toolResult(call.id(), result.content()));
                toolCalls++;
            }
        }
        return new AgentOutcome(
                Optional.empty(),
                added,
                toolCalls >= limits.maxToolCalls() ? AgentOutcome.Ending.TOOL_LIMIT : AgentOutcome.Ending.STEP_LIMIT,
                toolCalls);
    }

    private static void append(List<AgentMessage> messages, List<AgentMessage> added, AgentMessage message) {
        messages.add(message);
        added.add(message);
    }
}
