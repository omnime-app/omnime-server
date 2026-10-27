package com.jaeychoi.omnime.domain.assistant;

import java.util.List;

import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;

/**
 * 모델의 답 한 번. 도구 호출 부탁이 있으면 실행기는 그것을 처리하고 다시 묻고, 없으면 끝난다.
 *
 * @param model 실제로 답한 모델(라우팅 때문에 설정과 다를 수 있다). 장부와 제안의 근거에 남는다
 */
public record AgentModelReply(String text, List<ToolCall> toolCalls, String model, AgentUsage usage) {
    public AgentModelReply {
        text = text == null ? "" : text;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        model = model == null ? "" : model;
        usage = usage == null ? AgentUsage.unreported() : usage;
    }

    public static AgentModelReply answer(String text) {
        return new AgentModelReply(text, List.of(), "", AgentUsage.unreported());
    }

    public static AgentModelReply calls(ToolCall... calls) {
        return new AgentModelReply("", List.of(calls), "", AgentUsage.unreported());
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
