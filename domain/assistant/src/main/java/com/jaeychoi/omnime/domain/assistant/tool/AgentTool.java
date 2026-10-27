package com.jaeychoi.omnime.domain.assistant.tool;

/**
 * 에이전트가 쓸 수 있는 일 하나. 앱 화면이 쓰는 유스케이스를 같은 권한 검사로 부른다.
 *
 * <p>저장소를 직접 읽지 않는다 — 앞에서 확인했다고 믿고 id만으로 읽는 메서드를 여기서 쓰면 권한 검사를 건너뛴다.
 * 일정을 바꾸는 도구는 캘린더를 고치지 않고 요청자 앞으로 제안만 만든다.
 *
 * <p>찾지 못했거나 볼 수 없으면 {@link ToolRejectedException#notFound()}를 던진다. 두 경우를 가르지 않는다.
 */
public interface AgentTool {
    ToolSpec spec();

    ToolOutput execute(ToolInput input, ToolContext context);
}
