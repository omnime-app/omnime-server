package com.jaeychoi.omnime.domain.assistant.tool;

/** 도구 입력 칸의 모양. id 칸은 없다 — 무엇을 가리킬 때는 {@link #REF}로 참조만 받는다. */
public enum ToolParamType {
    TEXT,
    INTEGER,
    BOOLEAN,
    TEXT_LIST,
    REF
}
