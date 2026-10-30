package com.jaeychoi.omnime.app.api.e2e;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

/**
 * 정확도 실측의 발자국 — 사람마다 어느 에이전트가 무슨 도구를 무엇으로 불렀고 무엇을 받았는지. 틀린 문항의 까닭을 다시 재지 않고 보려고
 * 남긴다(2026-10-28: 결과 파일에 통과·실패만 있어 "할 일 완료"가 왜 틀렸는지 알 수 없었다). 실측에서만 쓴다.
 */
final class AgentTraces implements AgentModel {
    private static final int CLIP = 300;
    private static final Map<UUID, List<String>> LINES = new ConcurrentHashMap<>();

    private final AgentModel model;

    AgentTraces(AgentModel model) {
        this.model = model;
    }

    @Override
    public AgentModelReply next(AgentModelRequest request) {
        List<String> lines = LINES.computeIfAbsent(request.principal().userId(), user -> new ArrayList<>());
        List<AgentMessage> messages = request.messages();
        if (!messages.isEmpty()) {
            AgentMessage last = messages.getLast();
            if (last.role() == AgentMessage.Role.TOOL) {
                lines.add("  <- " + clip(last.text()));
            } else if (last.role() == AgentMessage.Role.USER) {
                lines.add("[" + request.agentKey() + "] user: " + clip(last.text()));
            }
        }
        AgentModelReply reply = model.next(request);
        for (ToolCall call : reply.toolCalls()) {
            lines.add("[" + request.agentKey() + "] " + call.name() + " "
                    + clip(call.arguments().toString()));
        }
        if (reply.toolCalls().isEmpty() && reply.text() != null) {
            lines.add("[" + request.agentKey() + "] says: " + clip(reply.text()));
        }
        return reply;
    }

    /** 지우지 않고 지금까지의 줄 — 한 문항 안에서 이번 턴이 어느 에이전트로 갔는지 볼 때. */
    static List<String> peek(UUID userId) {
        List<String> lines = LINES.get(userId);
        return lines == null ? List.of() : List.copyOf(lines);
    }

    static List<String> take(UUID userId) {
        List<String> lines = LINES.remove(userId);
        return lines == null ? List.of() : List.copyOf(lines);
    }

    private static String clip(String text) {
        String line = text == null ? "" : text.replace('\n', ' ');
        return line.length() > CLIP ? line.substring(0, CLIP) + "…" : line;
    }
}
