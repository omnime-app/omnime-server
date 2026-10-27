package com.jaeychoi.omnime.domain.assistant;

/** 에이전트 지시문 원문. 지금의 지시문 판 관리(카탈로그·DB 판)가 채운다. */
public interface AgentPrompts {
    String textOf(String promptKey);
}
