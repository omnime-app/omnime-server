package com.jaeychoi.omnime.domain.assistant.tool;

/** 도구 입력 칸의 모양. id 칸은 없다 — 무엇을 가리킬 때는 {@link #REF}로 참조만 받는다. */
public enum ToolParamType {
    TEXT,
    INTEGER,
    BOOLEAN,
    TEXT_LIST,
    REF,
    /**
     * 같은 모양의 항목 여럿 — 항목마다 칸이 {@link ToolParam#fields}다. 항목 하나가 어긋나도 호출 전체를 막지 않고 그 항목만 까닭과 함께 뺀다
     * ({@link ToolInput#items}). 참조 칸과 겹친 목록은 항목에 두지 않는다.
     */
    OBJECT_LIST
}
