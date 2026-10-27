package com.jaeychoi.omnime.domain.assistant;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

/**
 * 정해 둔 답을 차례로 내는 가짜 모델. 받은 요청을 모두 남겨, 모델에게 무엇이 갔는지 시험이 볼 수 있게 한다.
 *
 * <p>답은 앞 요청을 보고 만들 수 있다 — 도구 결과에서 참조를 꺼내 다음 부탁에 쓰는 식으로.
 */
public final class ScriptedAgentModel implements AgentModel {
    private final Deque<Function<AgentModelRequest, AgentModelReply>> script = new ArrayDeque<>();
    private final List<AgentModelRequest> requests = new ArrayList<>();

    public ScriptedAgentModel then(AgentModelReply reply) {
        script.add(request -> reply);
        return this;
    }

    public ScriptedAgentModel then(Function<AgentModelRequest, AgentModelReply> reply) {
        script.add(reply);
        return this;
    }

    @Override
    public synchronized AgentModelReply next(AgentModelRequest request) {
        requests.add(request);
        Function<AgentModelRequest, AgentModelReply> reply = script.poll();
        return reply == null ? AgentModelReply.answer("") : reply.apply(request);
    }

    public List<AgentModelRequest> requests() {
        return List.copyOf(requests);
    }

    /** 모델에게 간 모든 글(지시문·대화·도구 결과·도구 설명)을 이어 붙인 것. 새면 안 되는 글을 찾을 때 쓴다. */
    public String everythingSent() {
        StringBuilder sent = new StringBuilder();
        for (AgentModelRequest request : requests) {
            sent.append(request.systemPrompt()).append('\n');
            request.messages().forEach(message -> sent.append(message.text()).append('\n'));
            request.tools().forEach(tool -> sent.append(tool.description()).append('\n'));
        }
        return sent.toString();
    }
}
