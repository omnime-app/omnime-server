package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentOutcome;
import com.jaeychoi.omnime.domain.assistant.AgentRunner;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;

/**
 * 안내 에이전트가 전문 에이전트에게 일을 맡기는 도구({@code ask_<key>}).
 *
 * <p>맡은 에이전트는 같은 사람, 같은 대화로 돈다 — 신원과 참조 표가 그대로 이어지고, 권한도 같은 관문을 지난다.
 * 맡은 쪽이 다시 맡기지는 못한다(한 겹까지).
 *
 * <p>오염 표시({@link TurnTaint})도 같은 것을 쓴다 — 맡은 쪽이 남의 글을 읽었으면 돌아온 요약(모델이 쓴 글이다)을 받은 안내의 턴도 오염된 턴이고,
 * 안내가 그 뒤에 다른 에이전트에게 맡긴 일도 바로 하지 못한다. 그런 턴의 요약은 {@code {"user_text": …}}로 감싸 돌려준다 — 맡은 쪽이 남의 글을
 * 옮겨 적었을 수 있고, 다음 턴 대화에 다시 실을 때 지워진다.
 *
 * <p><b>맡은 쪽이 만든 카드는 결과에 참조로 싣는다</b> — 맡은 쪽의 도구 결과는 대화에 남지 않고 이 결과만 남는다. 요약만 돌려주면 다음 턴의 어느
 * 에이전트도 앞 턴의 기다리는 카드(p1·a1)를 가리킬 수 없었다(실측 10-31: "아까 미용실 5시로 해줘"가 기다리는 p1을 고치지 못하고 카드를 하나 더
 * 만들었다). 칸은 맡은 쪽 도구가 돌려준 그대로(종류·기다림·바로 함)다.
 */
public final class AskAgentTool implements AgentTool {
    private final AgentDefinition delegate;
    private final ToolSpec spec;
    private final Supplier<AgentRunner> runner;
    private final ConversationRefs refs;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** {@code runner}는 나중에 받는다 — 실행기가 관문을, 관문이 이 도구를 들고 있어 서로를 먼저 만들 수 없다. */
    public AskAgentTool(
            AgentDefinition delegate,
            String description,
            String progressLabel,
            Supplier<AgentRunner> runner,
            ConversationRefs refs) {
        this.delegate = delegate;
        this.refs = refs;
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
        int madeBefore = context.trail().all().size();
        AgentOutcome outcome =
                runner.get().run(delegate, context.delegatedTo(delegate.key()), List.of(), input.requireText("task"));
        Map<String, Object> notes = new LinkedHashMap<>();
        String summary = outcome.answer().orElse("");
        // 오염된 턴의 요약은 남의 글을 옮겼을 수 있다 — 자료 칸으로 감싸 이 턴에서는 자료로 읽히고 다음 턴 대화에서는 지워진다.
        notes.put("summary", context.tainted() ? ToolOutput.userText(summary) : summary);
        notes.put("finished", outcome.ending() == AgentOutcome.Ending.ANSWERED);
        List<RunTrail.Produced> all = context.trail().all();
        List<ToolEntity> made = madeIn(context, new LinkedHashSet<>(all.subList(madeBefore, all.size())), outcome);
        ToolOutput output = new ToolOutput(made, notes);
        return context.tainted() ? output.withOthersText() : output;
    }

    /** 맡은 쪽이 이번에 만든 것 — 칸은 맡은 쪽 도구 결과에서 같은 참조의 항목을 찾아 옮긴다(글자·수·참거짓만). */
    private List<ToolEntity> madeIn(ToolContext context, LinkedHashSet<RunTrail.Produced> made, AgentOutcome outcome) {
        List<ToolEntity> entities = new ArrayList<>();
        for (RunTrail.Produced item : made) {
            String ref =
                    refs.register(context.conversationId(), context.principal().userId(), item.kind(), item.id());
            Map<String, Object> fields = new LinkedHashMap<>();
            itemWithRef(outcome.added(), ref)
                    .ifPresent(found -> found.properties().forEach(field -> {
                        JsonNode value = field.getValue();
                        if (field.getKey().equals("ref") || !value.isValueNode() || value.isNull()) {
                            return;
                        }
                        fields.put(
                                field.getKey(),
                                value.isBoolean()
                                        ? value.asBoolean()
                                        : value.isNumber() ? value.numberValue() : value.asText());
                    }));
            entities.add(new ToolEntity(item.kind(), item.id(), fields));
        }
        return entities;
    }

    private static Optional<JsonNode> itemWithRef(List<AgentMessage> messages, String ref) {
        for (AgentMessage message : messages.reversed()) {
            if (message.role() != AgentMessage.Role.TOOL) {
                continue;
            }
            JsonNode body;
            try {
                body = JSON.readTree(message.text());
            } catch (JsonProcessingException notJson) {
                continue;
            }
            for (JsonNode item : body.path("items")) {
                if (ref.equals(item.path("ref").asText())) {
                    return Optional.of(item);
                }
            }
        }
        return Optional.empty();
    }
}
