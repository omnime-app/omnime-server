package com.jaeychoi.omnime.domain.assistant.tool;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.ref.ConversationRefs;
import com.jaeychoi.omnime.domain.assistant.ref.EntityKind;
import com.jaeychoi.omnime.domain.assistant.ref.EntityVisibility;
import com.jaeychoi.omnime.domain.assistant.ref.RefAlias;

/**
 * 모든 도구 호출이 지나는 한 곳. 모델을 믿지 않고 여기서 권한을 강제한다.
 *
 * <ol>
 *   <li>이 에이전트에게 허락된 도구인가
 *   <li>입력 모양이 맞는가 — 모르는 칸, 모양이 다른 값, id처럼 생긴 글자를 받지 않는다
 *   <li>참조 칸을 푼다 — 이 대화에 서버가 내준 참조만, 그리고 지금도 볼 수 있는 것만
 *   <li>도구를 실행한다
 *   <li>결과를 내보내기 전에 하나하나 다시 묻는다 — 볼 수 없는 것은 빼고, 볼 수 있는 것은 참조로 바꾼다
 * </ol>
 *
 * <p>제안·카드를 만드는 도구({@link AgentTool#proposes})는 한 응답(맡긴 에이전트까지 같은 {@link RunTrail})이 이미 상한만큼
 * 만들었으면 실행하지 않고 {@value #PROPOSAL_LIMIT_REACHED}를 돌려준다 — 지시문이 아니라 여기서 센다(2026-10-28 사용자: 5개, 2026-10-31 15개).
 *
 * <p>걸리면 실행을 멈추지 않고 모델에게 짧은 오류를 돌려준다. 결과 글에 id 모양이 있으면 {@value #MASKED}로 가려 보낸다 —
 * 도구가 id를 잘못 담았어도 모델에게 가지 않고, 사람이 쓴 글(일정 제목·메모·닉네임)에 id 모양이 있어도 실행이 멈추지 않는다
 * (2026-10-28 교차 검증: 멈추면 남이 지은 모임 일정 제목 하나로 내 대화가 막혔다).
 *
 * <p>참조 칸에 다른 종류의 참조가 오면 등록된 {@link RefAlias}로만 읽는다 — 넣은 카드(p1)를 일정 칸에 대면 그 카드가 만든 일정이다.
 *
 * <p><b>남의 글을 낸 결과는 턴을 오염시킨다</b>({@link TurnTaint}) — 도구가 {@link AgentTool#surfacesOthersText}나 {@link
 * ToolOutput#othersText}로 밝히면 결과를 모델에게 보내기 전에 표시를 단다. 그 뒤의 바로 하기는 도구 쪽이 표시를 보고 카드로 돌리고, 카드 없는
 * 쓰기({@link AgentTool#cardWhenTainted})는 같은 일을 하는 확인 카드가 된다 — 그 호출은 카드 상한에 든다.
 *
 * <p>제안·카드를 만드는 도구는 칸에 없어도 {@value #CONFIDENCE} 칸을 받고 버린다(2026-10-29 교차 검증). 지시문이 확신을 내라고 하니
 * 모델이 어느 카드 도구에나 붙여 보내는데, 모르는 칸으로 걸리면 카드가 하나도 나가지 않는다. 바로 할 수 있는 도구만 그 칸을 적고 읽는다.
 */
public final class ToolGate {
    /** 카드 도구가 언제나 받는 확신 칸 — 적지 않은 도구는 버린다. */
    static final String CONFIDENCE = "confidence";

    static final String MASKED = "(id)";
    /** 한 응답의 제안·카드가 상한에 닿았다. 모델은 "더 있어요"라고 말한다. */
    public static final String PROPOSAL_LIMIT_REACHED = "PROPOSAL_LIMIT_REACHED";

    private static final Pattern UUID_LIKE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final Map<String, AgentTool> tools;
    private final ConversationRefs refs;
    private final EntityVisibility visibility;
    private final ToolCallLog log;
    private final ObjectMapper json;
    private final int maxProposals;
    private final List<RefAlias> aliases;

    /** 제안 수의 상한이 없는 관문(시험). */
    public ToolGate(
            List<AgentTool> tools,
            ConversationRefs refs,
            EntityVisibility visibility,
            ToolCallLog log,
            ObjectMapper json) {
        this(tools, refs, visibility, log, json, Integer.MAX_VALUE);
    }

    /** @param maxProposals 한 응답이 만들 수 있는 제안·카드 수 */
    public ToolGate(
            List<AgentTool> tools,
            ConversationRefs refs,
            EntityVisibility visibility,
            ToolCallLog log,
            ObjectMapper json,
            int maxProposals) {
        this(tools, refs, visibility, log, json, maxProposals, List.of());
    }

    /** @param aliases 참조 칸이 받아 줄 다른 종류의 참조 */
    public ToolGate(
            List<AgentTool> tools,
            ConversationRefs refs,
            EntityVisibility visibility,
            ToolCallLog log,
            ObjectMapper json,
            int maxProposals,
            List<RefAlias> aliases) {
        if (maxProposals < 1) {
            throw new IllegalArgumentException("maxProposals must be positive");
        }
        this.maxProposals = maxProposals;
        this.aliases = List.copyOf(aliases);
        this.tools = tools.stream()
                .collect(Collectors.toUnmodifiableMap(tool -> tool.spec().name(), Function.identity()));
        this.refs = refs;
        this.visibility = visibility;
        this.log = log;
        this.json = json;
    }

    /** 이 에이전트에게 보일 도구 목록. 정의에 없는 도구 이름이 있으면 조립 잘못이라 바로 실패한다. */
    public List<ToolSpec> specsFor(AgentDefinition definition) {
        return definition.toolNames().stream()
                .sorted()
                .map(name -> Optional.ofNullable(tools.get(name))
                        .orElseThrow(() -> new IllegalStateException(
                                "agent " + definition.key() + " lists an unregistered tool: " + name))
                        .spec())
                .toList();
    }

    public Optional<String> progressLabelOf(String toolName) {
        return Optional.ofNullable(tools.get(toolName)).map(tool -> tool.spec().progressLabel());
    }

    /**
     * 사람이 고른 것을 이 대화의 참조로 — 보이는 것일 때만. 모델이 고른 것이 아니라 사람이 앱에서 고른 것이라 도구 호출 없이 들어온다.
     */
    public Optional<String> introduce(ToolContext context, EntityKind kind, UUID id) {
        if (!visibility.visibleTo(context.principal(), kind, id)) {
            return Optional.empty();
        }
        return Optional.of(
                refs.register(context.conversationId(), context.principal().userId(), kind, id));
    }

    public ToolResult call(AgentDefinition definition, ToolContext context, ToolCall call) {
        AgentTool tool = tools.get(call.name());
        if (tool == null) {
            return rejected(context, call, ToolCallOutcome.UNKNOWN_TOOL, "");
        }
        if (!definition.allows(call.name())) {
            return rejected(context, call, ToolCallOutcome.NOT_ALLOWED, "");
        }
        boolean proposes = tool.proposes() || (tool.cardWhenTainted() && context.tainted());
        if (proposes && context.trail().all().size() >= maxProposals) {
            if (tool.continuable()) {
                // 이어 찾을 수 있는 도구가 상한에 막혔다 — 남은 일정이 있다(사진 이어 찾기의 "더 있음").
                context.continuation().more();
            }
            return delivered(definition, context, call, ToolOutput.note("not_proposed", PROPOSAL_LIMIT_REACHED));
        }
        try {
            ToolInput input = inputOf(
                    tool,
                    call.arguments(),
                    context,
                    maxProposals - context.trail().all().size());
            ToolOutput output = tool.execute(input, context);
            if (tool.surfacesOthersText() || output.othersText()) {
                // 결과가 모델에게 가기 전에 단다 — 이 결과를 읽은 모델의 다음 호출부터 바로 하기가 막힌다.
                context.taint().mark();
            }
            return delivered(definition, context, call, output);
        } catch (ToolRejectedException rejection) {
            return rejected(context, call, rejection.outcome(), rejection.detail());
        }
    }

    private ToolInput inputOf(AgentTool tool, JsonNode arguments, ToolContext context, int proposalsLeft) {
        if (!arguments.isObject()) {
            throw ToolRejectedException.invalidInput("arguments must be an object");
        }
        ToolSpec spec = tool.spec();
        ObjectNode object = (ObjectNode) arguments;
        Map<String, ToolParam> params =
                spec.params().stream().collect(Collectors.toMap(ToolParam::name, Function.identity()));
        if (tool.proposes() && !params.containsKey(CONFIDENCE) && object.has(CONFIDENCE)) {
            object = object.deepCopy();
            object.remove(CONFIDENCE);
        }
        for (String name : (Iterable<String>) object::fieldNames) {
            if (!params.containsKey(name)) {
                throw ToolRejectedException.invalidInput("unknown field: " + name);
            }
        }
        Map<String, UUID> resolved = new HashMap<>();
        Map<String, List<ToolItem>> items = new HashMap<>();
        for (ToolParam param : spec.params()) {
            JsonNode value = object.get(param.name());
            if (value == null || value.isNull()) {
                if (param.required()) {
                    throw ToolRejectedException.invalidInput("missing field: " + param.name());
                }
                continue;
            }
            checkShape(param, value);
            if (param.type() == ToolParamType.OBJECT_LIST) {
                items.put(param.name(), itemsOf(param, (ArrayNode) value));
                continue;
            }
            if (param.type() != ToolParamType.REF) {
                continue;
            }
            try {
                resolved.put(param.name(), resolveRef(param, value.asText(), context));
            } catch (ToolRejectedException unknown) {
                if (!param.narrowsOnly()) {
                    throw unknown;
                }
                // 좁히기만 하는 참조가 풀리지 않으면 이 칸만 빼고 부른다 — 찾는 범위는 그 사람이 볼 수 있는 것 그대로다.
                object = object.deepCopy();
                object.remove(param.name());
            }
        }
        return new ToolInput(object, resolved, items, proposalsLeft);
    }

    /**
     * 항목마다 따로 검사한다 — 모르는 칸·빠진 칸·모양이 다른 값·id 모양의 글자는 그 항목만 까닭과 함께 뺀다. 항목에는 참조 칸이 없다
     * ({@link ToolParam#objects}).
     */
    private static List<ToolItem> itemsOf(ToolParam list, ArrayNode values) {
        Map<String, ToolParam> fields =
                list.fields().stream().collect(Collectors.toMap(ToolParam::name, Function.identity()));
        List<ToolItem> items = new ArrayList<>();
        int position = 0;
        for (JsonNode value : values) {
            position++;
            ObjectNode item = (ObjectNode) value;
            try {
                for (String name : (Iterable<String>) item::fieldNames) {
                    if (!fields.containsKey(name)) {
                        throw ToolRejectedException.invalidInput("unknown field: " + name);
                    }
                }
                for (ToolParam field : list.fields()) {
                    JsonNode fieldValue = item.get(field.name());
                    if (fieldValue == null || fieldValue.isNull()) {
                        if (field.required()) {
                            throw ToolRejectedException.invalidInput("missing field: " + field.name());
                        }
                        continue;
                    }
                    checkShape(field, fieldValue);
                }
                items.add(ToolItem.valid(position, new ToolInput(item, Map.of())));
            } catch (ToolRejectedException wrong) {
                items.add(ToolItem.invalid(position, wrong.detail()));
            }
        }
        return List.copyOf(items);
    }

    private static void checkShape(ToolParam param, JsonNode value) {
        boolean fits =
                switch (param.type()) {
                    case TEXT, REF -> value.isTextual();
                    case INTEGER -> value.isIntegralNumber();
                    case BOOLEAN -> value.isBoolean();
                    case TEXT_LIST -> value.isArray() && allTextual((ArrayNode) value);
                    case OBJECT_LIST -> value.isArray() && allObjects((ArrayNode) value);
                };
        if (!fits) {
            throw ToolRejectedException.invalidInput("wrong type: " + param.name());
        }
        // 항목 목록은 항목마다 본다 — 한 항목의 id 모양 글자가 나머지를 막지 않는다(itemsOf).
        if (param.type() != ToolParamType.OBJECT_LIST && containsUuid(value)) {
            throw ToolRejectedException.invalidInput("ids are not accepted, use a ref: " + param.name());
        }
    }

    private UUID resolveRef(ToolParam param, String ref, ToolContext context) {
        var kind = param.refKind().orElseThrow();
        UUID id = refs.resolve(context.conversationId(), context.principal().userId(), kind, ref)
                .or(() -> aliased(kind, ref, context))
                .orElseThrow(ToolRejectedException::notFound);
        if (!visibility.visibleTo(context.principal(), kind, id)) {
            throw ToolRejectedException.notFound();
        }
        return id;
    }

    /** 이 칸의 종류로 읽는 다른 종류의 참조. 그 참조도 이 대화에 내준 것이고 지금 보일 때만이다. */
    private Optional<UUID> aliased(EntityKind kind, String ref, ToolContext context) {
        for (RefAlias alias : aliases) {
            if (!alias.to().equals(kind)) {
                continue;
            }
            Optional<UUID> found = refs.resolve(
                            context.conversationId(), context.principal().userId(), alias.from(), ref)
                    .filter(id -> visibility.visibleTo(context.principal(), alias.from(), id))
                    .flatMap(id -> alias.lookup().of(context.principal(), id));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private ToolResult delivered(AgentDefinition definition, ToolContext context, ToolCall call, ToolOutput output) {
        ObjectNode body = json.createObjectNode();
        output.notes().forEach((key, value) -> body.set(key, safeValue(call.name(), value)));
        ArrayNode items = body.putArray("items");
        int limit = definition.limits().toolResultChars();
        int returned = 0;
        int dropped = 0;
        boolean truncated = false;
        for (ToolEntity entity : output.entities()) {
            if (!visibility.visibleTo(context.principal(), entity.kind(), entity.id())) {
                dropped++;
                continue;
            }
            ObjectNode item = json.createObjectNode();
            item.put("kind", entity.kind().name());
            item.put(
                    "ref",
                    refs.register(context.conversationId(), context.principal().userId(), entity.kind(), entity.id()));
            entity.fields().forEach((key, value) -> item.set(key, safeValue(call.name(), value)));
            if (write(body).length() + write(item).length() + 1 > limit) {
                truncated = true;
                break;
            }
            items.add(item);
            returned++;
        }
        if (truncated) {
            body.put("truncated", true);
        }
        log.record(new ToolCallLog.Entry(
                context.principal(), context.agentKey(), call.name(), ToolCallOutcome.OK, returned, dropped));
        return new ToolResult(write(body), ToolCallOutcome.OK);
    }

    private JsonNode safeValue(String toolName, Object value) {
        return masked(json.valueToTree(value));
    }

    /** 글 속 id 모양을 가린다. 모양을 보존하려고 새 노드를 만든다(도구가 넘긴 값을 고치지 않는다). */
    private JsonNode masked(JsonNode node) {
        if (node.isTextual()) {
            String text = node.asText();
            return UUID_LIKE.matcher(text).find()
                    ? json.getNodeFactory().textNode(UUID_LIKE.matcher(text).replaceAll(MASKED))
                    : node;
        }
        if (node.isArray()) {
            ArrayNode copy = json.createArrayNode();
            node.forEach(child -> copy.add(masked(child)));
            return copy;
        }
        if (node.isObject()) {
            ObjectNode copy = json.createObjectNode();
            node.properties().forEach(field -> copy.set(field.getKey(), masked(field.getValue())));
            return copy;
        }
        return node;
    }

    private ToolResult rejected(ToolContext context, ToolCall call, ToolCallOutcome outcome, String detail) {
        ObjectNode body = json.createObjectNode().put("error", outcome.modelError());
        if (!detail.isBlank()) {
            body.put("detail", detail);
        }
        log.record(new ToolCallLog.Entry(context.principal(), context.agentKey(), call.name(), outcome, 0, 0));
        return new ToolResult(write(body), outcome);
    }

    private static boolean allObjects(ArrayNode array) {
        for (JsonNode item : array) {
            if (!item.isObject()) {
                return false;
            }
        }
        return true;
    }

    private static boolean allTextual(ArrayNode array) {
        for (JsonNode item : array) {
            if (!item.isTextual()) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsUuid(JsonNode node) {
        if (node.isTextual()) {
            return UUID_LIKE.matcher(node.asText()).find();
        }
        for (JsonNode child : node) {
            if (containsUuid(child)) {
                return true;
            }
        }
        return false;
    }

    private String write(JsonNode node) {
        try {
            return json.writeValueAsString(node);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("could not write a tool result", failure);
        }
    }
}
