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

    /**
     * 제안이나 확인 카드를 만드는 도구인가. 한 응답이 내미는 수의 상한({@link ToolGate})이 이것만 센다 — 보기 도구는 세지 않는다.
     */
    default boolean proposes() {
        return false;
    }

    /**
     * 이 도구의 결과에 늘 다른 사람이 쓴 글(남의 닉네임·하고 싶은 말·근무 바꾸기의 말·남이 지은 이름)이 실릴 수 있는가. 참이면 관문이 결과를 낼 때마다
     * 턴에 오염 표시를 단다({@link TurnTaint}). 결과마다 다르면 {@link ToolOutput#withOthersText}로 밝힌다.
     */
    default boolean surfacesOthersText() {
        return false;
    }
}
