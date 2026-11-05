package com.jaeychoi.omnime.app.api.config.assistant.shift;

import java.util.List;

import com.jaeychoi.omnime.domain.assistant.tool.AgentTool;

/** 개인 근무의 읽기 도구 묶음(근무 종류 보기·근무 합계) — 관문이 함께 든다. 카드 도구는 카드의 실행기이기도 해서 따로 빈이다. */
public record ShiftReadTools(List<AgentTool> tools) {

    public ShiftReadTools {
        tools = List.copyOf(tools);
    }
}
