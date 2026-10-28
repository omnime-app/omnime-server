package com.jaeychoi.omnime.domain.assistant;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/**
 * 에이전트 지시문 원문. 지금의 지시문 판 관리(카탈로그·DB 판)가 채운다.
 *
 * <p>요청마다 바뀌는 값(오늘 날짜·시간대)은 채우는 쪽이 <b>글 맨 끝</b>에만 둔다. 앞부분이 모든 요청에서 같아야 제공자의 접두어
 * 캐시를 탄다.
 */
public interface AgentPrompts {
    String textOf(String promptKey, ToolContext context);
}
