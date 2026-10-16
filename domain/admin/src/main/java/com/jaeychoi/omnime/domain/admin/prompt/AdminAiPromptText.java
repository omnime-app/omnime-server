package com.jaeychoi.omnime.domain.admin.prompt;

/** 판 하나의 글. 개발자가 쓴 지시문이라 사용자 글이 아니다 — 열어도 감사 로그를 남기지 않는다. */
public record AdminAiPromptText(String key, String version, int schema, String body) {}
