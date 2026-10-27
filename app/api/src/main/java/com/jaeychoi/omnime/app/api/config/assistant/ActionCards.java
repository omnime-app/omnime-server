package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.action.PendingAction;
import com.jaeychoi.omnime.domain.assistant.action.PendingActions;
import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;
import com.jaeychoi.omnime.domain.assistant.tool.ToolEntity;
import com.jaeychoi.omnime.domain.assistant.tool.ToolOutput;

/** 확인 카드를 남기는 도구들(모임 관리·메모)이 함께 쓰는 한 줄. */
final class ActionCards {

    /** 카드 한 줄에 싣는 사람의 글 길이. 넘으면 줄임표로 자른다 — 전체는 카드의 보이는 칸에 있다. */
    static final int SUMMARY_CHARS = 30;

    private ActionCards() {}

    static String clipped(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() > SUMMARY_CHARS ? line.substring(0, SUMMARY_CHARS) + "…" : line;
    }

    /** 카드를 남기고 모델에게는 "확인을 기다린다"만 알린다. 실행했다고 말할 거리를 주지 않는다. */
    static ToolOutput offer(
            PendingActions actions, ToolContext context, String kind, ObjectNode payload, String summary) {
        PendingAction action = actions.offer(context, kind, payload, summary);
        context.trail().produced(AssistantKinds.ACTION, action.id());
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("kind", kind);
        fields.put("waiting_for", "the user to confirm on the card");
        return ToolOutput.of(List.of(new ToolEntity(AssistantKinds.ACTION, action.id(), fields)));
    }
}
