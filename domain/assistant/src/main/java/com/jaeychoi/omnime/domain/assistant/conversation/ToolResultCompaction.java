package com.jaeychoi.omnime.domain.assistant.conversation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;

/**
 * 앞 턴의 도구 결과를 다시 보낼 때 짧게 줄인다. 사람 말과 Omni 답은 그대로 둔다.
 *
 * <p>앞 대화의 글자 수 상한은 줄 전부를 센다. 일정 목록 같은 도구 결과 하나가 수천 자라 그대로 보내면 상한이 금방 차고, 정작 이어 갈 앞의 사람
 * 말이 먼저 빠진다(2026-10-28). 앞 결과에서 모델에게 남아야 하는 것은 무엇을 불렀고 어떻게 끝났는지, 까닭 코드, 그리고 다시 가리킬 참조와
 * 알아볼 이름·날짜뿐이다 — 자세한 칸이 필요하면 모델이 참조로 다시 부른다. 참조는 대화마다 저장되어 있어 글을 줄여도 그대로 풀린다.
 *
 * <p><b>남의 글은 길이와 상관없이 지운다</b>({@code {"user_text": …}}, {@link ToolOutput#userText}). 다른 사람이 쓴 하고 싶은 말·근무
 * 바꾸기의 말은 그 턴의 자료였을 뿐이다 — 다음 턴까지 실어 가면 그 글에 숨은 지시가 오염 표시({@code TurnTaint}) 없는 새 턴에 들어간다. 필요하면
 * 모델이 도구를 다시 부른다(그 턴은 다시 오염된다).
 *
 * <p>저장된 줄은 고치지 않는다. 요청에 실을 때만 줄인다. 줄 수와 짝(도구 호출 id)도 그대로다 — 호출과 결과 중 하나만 빠지면 모델 API가
 * 거절한다.
 */
public final class ToolResultCompaction {
    /** 이것보다 짧게는 줄일 수 없다 — 도구 이름·결과·참조 한둘이 들어갈 자리. */
    private static final int MIN_CHARS = 80;

    /** 덧말(개수·까닭 코드) 값 하나의 글자 수. 맡긴 에이전트의 요약처럼 긴 덧말은 앞머리만 남는다. */
    private static final int NOTE_CHARS = 80;

    /** 항목 하나에서 이름·날짜 같은 칸 하나의 글자 수. */
    private static final int LABEL_CHARS = 30;

    /** 항목 하나(참조 + 칸들)의 글자 수. */
    private static final int ITEM_CHARS = 80;

    /** 항목에서 남기는 칸 — 알아볼 이름, 언제, 제안의 종류와 상태, 확인을 기다리는 카드인지. 나머지(장소·반복·참여자…)는 참조로 다시 부르면 된다. */
    private static final List<String> LABELS = List.of(
            "title", "name", "text", "start", "date", "type", "status", "applied", "waiting_because", "waiting_for");

    /**
     * 카드(제안)를 낸 결과의 글자 수 — 한 응답의 카드 상한 15장이 다 들어갈 만큼. 카드는 회원이 다음 말에서 가장 자주 가리키는 것이라("숲 체험은
     * 11시야", "해님반 것은 빼 줘") 몇 장에서 끊으면 나머지 참조를 모델이 모른다(실측 11-02: 8장 중 2~3장만 남아 "나머지는 확인할 수 없어요").
     */
    private static final int CARD_CHARS = 1400;

    private static final String SHORTENED = "(shortened) ";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final int maxChars;

    /** @param maxChars 앞 턴의 도구 결과 하나를 다시 보낼 때의 글자 수 상한 */
    public ToolResultCompaction(int maxChars) {
        if (maxChars < MIN_CHARS) {
            throw new IllegalArgumentException("tool result chars must be at least " + MIN_CHARS);
        }
        this.maxChars = maxChars;
    }

    /** 줄 수·순서·짝은 그대로, 도구 결과의 글만 줄인다. */
    public List<AgentMessage> compact(List<AgentMessage> messages) {
        Map<String, String> toolNames = new HashMap<>();
        List<AgentMessage> compacted = new ArrayList<>(messages.size());
        for (AgentMessage message : messages) {
            message.toolCalls().forEach(call -> toolNames.put(call.id(), call.name()));
            if (message.role() != AgentMessage.Role.TOOL) {
                compacted.add(message);
                continue;
            }
            String toolCallId = message.toolCallId().orElse("");
            String name = toolNames.getOrDefault(toolCallId, "tool");
            compacted.add(new AgentMessage(
                    AgentMessage.Role.TOOL, compact(name, message.text()), List.of(), message.toolCallId()));
        }
        return List.copyOf(compacted);
    }

    /** 남의 글을 지운 자리. */
    static final String REMOVED = "(removed: another person's text)";

    /** 남의 글을 지우고, 상한 안이면 그대로 둔다 — 짧은 결과는 줄일수록 잃기만 한다. */
    String compact(String toolName, String original) {
        String content = withoutOthersText(original);
        if (content.length() <= maxChars) {
            return content;
        }
        JsonNode body = parsed(content).orElse(null);
        if (body == null || !body.isObject()) {
            return clip(SHORTENED + toolName + ": " + content, maxChars);
        }
        StringBuilder head = new StringBuilder(SHORTENED).append(toolName);
        body.properties().forEach(field -> {
            if (!field.getKey().equals("items") && !field.getKey().equals("truncated")) {
                head.append(' ').append(field.getKey()).append('=').append(clip(scalar(field.getValue()), NOTE_CHARS));
            }
        });
        JsonNode items = body.path("items");
        boolean truncated = body.path("truncated").asBoolean(false);
        if (!items.isArray() || items.isEmpty()) {
            return clip(head + (truncated ? " (… more)" : ""), maxChars);
        }
        int limit = holdsCards(items) ? Math.max(maxChars, CARD_CHARS) : maxChars;
        if (content.length() <= limit && limit > maxChars) {
            return content;
        }
        StringBuilder text = new StringBuilder(head).append(':');
        int total = items.size();
        int shown = 0;
        for (JsonNode item : items) {
            String part = (shown == 0 ? " " : "; ") + clip(itemOf(item), ITEM_CHARS);
            // 뒤에 더 남으면 끝 표시가 들어갈 자리를 비워 둔다 — 남은 수가 가장 클 때의 길이로.
            boolean more = shown + 1 < total || truncated;
            int marker = more ? moreOf(total, truncated).length() : 0;
            if (text.length() + part.length() + marker > limit) {
                break;
            }
            text.append(part);
            shown++;
        }
        int left = total - shown;
        if (left > 0 || truncated) {
            text.append(moreOf(left, truncated));
        }
        return clip(text.toString(), limit);
    }

    private static boolean holdsCards(JsonNode items) {
        for (JsonNode item : items) {
            if ("proposal".equals(item.path("kind").asText())) {
                return true;
            }
        }
        return false;
    }

    private static String itemOf(JsonNode item) {
        StringBuilder text = new StringBuilder(item.path("ref").asText("?"));
        for (String label : LABELS) {
            JsonNode value = item.get(label);
            if (value == null || value.isNull()) {
                continue;
            }
            if (value.isBoolean()) {
                if (value.asBoolean()) {
                    text.append(' ').append(label);
                }
                continue;
            }
            String shown = clip(scalar(value), LABEL_CHARS);
            if (!shown.isBlank()) {
                text.append(' ').append(label.equals("title") || label.equals("name") ? '"' + shown + '"' : shown);
            }
        }
        return text.toString();
    }

    private static String moreOf(int left, boolean truncated) {
        if (left <= 0) {
            return " (… more)";
        }
        return " (… " + left + (truncated ? "+" : "") + " more)";
    }

    private static String scalar(JsonNode value) {
        if (value.isValueNode()) {
            return value.asText();
        }
        return value.toString();
    }

    private static String clip(String text, int limit) {
        String single = text.replace('\n', ' ');
        if (single.length() <= limit) {
            return single;
        }
        return single.substring(0, limit - 1) + "…";
    }

    /** {@code {"user_text": …}}의 글을 지운다. JSON이 아니거나 그런 칸이 없으면 그대로다. */
    private static String withoutOthersText(String content) {
        if (!content.contains(ToolOutput.USER_TEXT)) {
            return content;
        }
        JsonNode body = parsed(content).orElse(null);
        if (body == null || !scrub(body)) {
            return content;
        }
        try {
            return JSON.writeValueAsString(body);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("could not rewrite a tool result", failure);
        }
    }

    /** @return 지운 것이 있다 */
    private static boolean scrub(JsonNode node) {
        boolean changed = false;
        if (node instanceof ObjectNode object) {
            if (object.has(ToolOutput.USER_TEXT)) {
                object.put(ToolOutput.USER_TEXT, REMOVED);
                changed = true;
            }
            for (JsonNode child : object) {
                changed |= scrub(child);
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                changed |= scrub(child);
            }
        }
        return changed;
    }

    private static Optional<JsonNode> parsed(String content) {
        try {
            return Optional.ofNullable(JSON.readTree(content));
        } catch (JsonProcessingException notJson) {
            return Optional.empty();
        }
    }
}
