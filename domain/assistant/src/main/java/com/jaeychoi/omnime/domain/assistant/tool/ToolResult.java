package com.jaeychoi.omnime.domain.assistant.tool;

/** 관문이 모델에게 돌려줄 글과, 호출이 어떻게 끝났는지. */
public record ToolResult(String content, ToolCallOutcome outcome) {}
