package com.jaeychoi.omnime.app.api.e2e;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Function;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.AgentModelRequest;

/** 시험이 정해 둔 답을 차례로 내고, 받은 요청을 모두 남긴다. 시험마다 {@link #reset}으로 비운다. */
final class ReplayingAgentModel implements AgentModel {
    private final Deque<Function<AgentModelRequest, AgentModelReply>> script = new ArrayDeque<>();
    private final List<AgentModelRequest> requests = new ArrayList<>();

    synchronized void reset() {
        script.clear();
        requests.clear();
    }

    synchronized ReplayingAgentModel then(Function<AgentModelRequest, AgentModelReply> reply) {
        script.add(reply);
        return this;
    }

    @Override
    public synchronized AgentModelReply next(AgentModelRequest request) {
        requests.add(request);
        Function<AgentModelRequest, AgentModelReply> reply = script.poll();
        return reply == null ? AgentModelReply.answer("") : reply.apply(request);
    }

    synchronized List<AgentModelRequest> requests() {
        return List.copyOf(requests);
    }

    synchronized String everythingSent() {
        StringBuilder sent = new StringBuilder();
        for (AgentModelRequest request : requests) {
            sent.append(request.systemPrompt()).append('\n');
            request.messages().forEach(message -> sent.append(message.text()).append('\n'));
        }
        return sent.toString();
    }
}
