package com.jaeychoi.omnime.domain.assistant;

import com.jaeychoi.omnime.domain.assistant.tool.ToolContext;

/**
 * 도구를 실행하기 직전에 사람에게 보일 한 줄("다음 주 저녁 보는 중").
 *
 * <p>문구는 도구가 정해 둔 것이다. 모델이 지어낸 글을 보내지 않는다.
 */
public interface AgentProgress {
    void toolStarted(ToolContext context, String label);

    AgentProgress NONE = (context, label) -> {};
}
